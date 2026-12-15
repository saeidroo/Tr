# درس ۴ — کیفیت حجم معاملات و شواهد نقدشوندگی

> وضعیت: مستند درس بر اساس تابع واقعی مخزن نوشته و ثبت می‌شود. تست‌های مرجع موجودند و اجرای مجموعهٔ یکپارچه در GitHub Actions تأیید شده است.
> کد مرجع: `backend/learning/storm_genesis_foundation.py`
> تابع واقعی: `analyze_volume_quality(bars, baseline_window=20, spread_bps=None, bid_depth_quote=None, ask_depth_quote=None)`
> تست مرجع: `tests/test_storm_genesis_foundation.py`

## ۱. هدف درس

این درس حجم مشاهده‌شده را نسبت به سابقهٔ همان دارایی توصیف می‌کند و در صورت وجود دادهٔ مستقل، چند شاهد نقدشوندگی را نگه می‌دارد. «حجم زیاد» به‌تنهایی مساوی نقدشوندگی بالا نیست. نقدشوندگی چند بُعد دارد: هزینهٔ معامله، سرعت اجرا، عمق سفارشات و اثر معامله بر قیمت. SEC و IMF نیز حجم/فعالیت معاملاتی، اسپرد و عمق دفتر سفارش را سنجه‌های متفاوت معرفی می‌کنند؛ هیچ سنجهٔ منفردی تمام مفهوم نقدشوندگی را پوشش نمی‌دهد.

## ۲. ورودی تابع و معنای فیلدها

تابع یک دنبالهٔ زمانی از کندل‌ها می‌گیرد. هر ردیف باید دست‌کم این فیلدها را داشته باشد:

| فیلد | واحد / معنا | الزام |
|---|---|---|
| `close` | قیمت بسته‌شدن | مثبت و متناهی |
| `volume` | حجم پایهٔ معامله‌شده در همان کندل | صفر یا مثبت |
| `quote_volume` | ارزش معامله‌شده بر حسب ارز مظنه | اختیاری؛ در نبود داده null می‌ماند |

پارامترهای اختیاری:

| پارامتر | معنا |
|---|---|
| `baseline_window` | تعداد کندل‌های قبلی مورد استفاده برای baseline؛ حداقل ۲ |
| `spread_bps` | اسپرد مشاهده‌شده بر حسب basis points؛ باید از منبع quote معتبر بیاید |
| `bid_depth_quote` | عمق سمت خرید بر حسب ارزش مظنه |
| `ask_depth_quote` | عمق سمت فروش بر حسب ارزش مظنه |

نکته: تابع فعلی برای spread و depth فقط تبدیل عددی انجام می‌دهد؛ اعتبار منبع، تازگی snapshot، سطح‌های دفتر سفارش و هم‌زمانی آن‌ها با کندل را خودش اثبات نمی‌کند. adapter باید این provenance را ضمیمه کند.

## ۳. محاسباتی که کد فعلی واقعاً انجام می‌دهد

### ۳.۱ حجم نسبی (Relative Volume)

حجم آخرین کندل معتبر بر میانهٔ حجم کندل‌های قبلی تقسیم می‌شود:

\[
RVOL_t = \frac{V_t}{median(V_{t-k},\ldots,V_{t-1})}
\]

در کد، آخرین کندل از baseline حذف می‌شود؛ بنابراین حجم جاری وارد مرجع خودش نمی‌شود. اگر median قبلی صفر یا در دسترس نباشد، خروجی null است. baseline کوتاه‌تر از پنجرهٔ درخواستی می‌تواند استفاده شود؛ تابع فعلی برای آن حداقل تعداد نمونهٔ جداگانه تعیین نکرده است.

### ۳.۲ حجم نسبی مظنه (Relative Quote Volume)

اگر quote volume آخرین کندل و median مقادیر قبلی در دسترس و مثبت باشند:

\[
RQV_t = \frac{QV_t}{median(QV_{prior})}
\]

اگر دادهٔ quote volume موجود نباشد، مقدار null می‌ماند. از base volume به‌تنهایی نباید quote volume یا ارزش دلاری را حدس زد.

### ۳.۳ تغییر حجم و بازده آخرین کندل

\[
PriceReturn_t = \frac{Close_t}{Close_{t-1}}-1
\]

\[
VolumeChange_t = \frac{V_t}{V_{t-1}}-1
\]

اگر حجم کندل قبلی صفر باشد، volume change برابر null می‌شود.

### ۳.۴ واگرایی توصیفی قیمت/حجم

کد فقط دو حالت را نام‌گذاری می‌کند:

- `price_up_volume_down`: قیمت بالا رفته و حجم کاهش یافته است.
- `price_down_volume_up`: قیمت پایین آمده و حجم افزایش یافته است.

این برچسب، به‌تنهایی واگرایی تکنیکال تأییدشده، ورود پول هوشمند، توزیع، انباشت یا جهت آینده را ثابت نمی‌کند. تابع فعلی برای سایر حالت‌ها null برمی‌گرداند.

### ۳.۵ اسپرد

ورودی `spread_bps` مستقیماً به خروجی منتقل می‌شود. تابع آن را از روی OHLCV نمی‌سازد و خودش best bid/ask را دریافت نمی‌کند.

اگر دادهٔ خام bid و ask موجود باشد، تعریف اسپرد نسبی متداول چنین است:

\[
Mid = \frac{Ask+Bid}{2}
\]

\[
Spread_{bps}=\frac{Ask-Bid}{Mid}\times 10,000
\]

این فرمول فقط زمانی قابل محاسبه است که bid و ask معتبر، مثبت، هم‌زمان و متعلق به همان بازار باشند. در نسخهٔ فعلی تابع، این محاسبه پیاده‌سازی نشده است؛ مقدار باید از منبع quote معتبر تأمین شود.

### ۳.۶ عدم‌توازن عمق (Depth Imbalance)

در صورت ارائهٔ هر دو سمت عمق و مثبت بودن مجموع:

\[
Imbalance = \frac{BidDepth-AskDepth}{BidDepth+AskDepth}
\]

محدودهٔ نظری این نسبت از ۱- تا ۱ است. مقدار مثبت یعنی عمق اعلام‌شدهٔ bid بیشتر است؛ مقدار منفی یعنی عمق ask بیشتر است. این صرفاً وضعیت snapshot است، نه پیش‌بینی حرکت قیمت. کد فعلی مقادیر منفی عمق را به‌طور صریح رد نمی‌کند؛ این مورد باید در اصلاح اعتبارسنجی ورودی پوشش داده شود.

## ۴. خروجی واقعی

تابع در حالت دادهٔ قابل پردازش این فیلدها را برمی‌گرداند:

- `status`, `version`, `lesson=4`, `valid_bars`
- `latest_price_return`
- `latest_base_volume`, `median_prior_base_volume`, `relative_volume`
- `latest_quote_volume`, `median_prior_quote_volume`, `relative_quote_volume`
- `volume_change`, `price_volume_divergence`
- `spread_bps`, `bid_depth_quote`, `ask_depth_quote`, `depth_imbalance`
- `invalid_liquidity_fields`: فهرست ورودی‌های اختیاری نقدشوندگی که منفی یا غیرمتناهی بوده‌اند و به‌جای ورود به شواهد، null شده‌اند.
- `score=None`

اگر نوع bars یا baseline_window نامعتبر باشد، status برابر `invalid_request` است. اگر کمتر از دو ردیف معتبر باقی بماند، `insufficient_data` برمی‌گردد. در ورودی زمان‌دار، timestampها باید مثبت، صحیح و اکیداً صعودی باشند؛ ترتیب نامعتبر یا ترکیب ناقص زمان‌های بسته‌شدن با `invalid_data` رد می‌شود. ورودی قدیمی بدون timestamp هنوز برای سازگاری قابل محاسبه است، اما `time_order_verified=False` می‌گیرد و ترتیب زمانی آن اثبات نشده است.

## ۵. نکات حیاتی برای استفاده در بازار رمزارز

1. حجم پایهٔ BTC، ETH و یک توکن کم‌قیمت بدون تبدیل واحد و ارزش دلاری قابل مقایسهٔ مستقیم نیست.
2. حجم تجمیعی چند صرافی ممکن است شامل بازارهای با کیفیت، نقدشوندگی و قواعد متفاوت باشد؛ منبع و نماد دقیق باید ثبت شود.
3. حجم اعلامی لزوماً حجم قابل اجرا نیست؛ حجم wash trading یا معاملات تکراری را از OHLCV نمی‌توان اثبات یا رد کرد.
4. عمق دفتر سفارش می‌تواند سریع لغو شود و الزاماً به همان اندازه قابل اجرا نیست.
5. snapshot دفتر سفارش باید timestamp، exchange، symbol، side، price level و واحد مقدار داشته باشد.
6. اسپرد باریک بدون عمق کافی تضمین اجرای سفارش بزرگ نیست؛ عمق زیاد بدون اسپرد مناسب نیز تمام هزینهٔ معامله را نشان نمی‌دهد.
7. برای اندازه‌گیری اثر قیمت، دادهٔ معاملات اجراشده و جهت‌دار لازم است؛ این تابع price impact را محاسبه نمی‌کند.
8. مقایسه باید با همان دارایی، صرافی، بازار و تایم‌فریم و baseline تاریخی همگن انجام شود.

## ۶. اتصال به کندل‌های روزهای قبل و نمرهٔ Genesis

این درس باید از همان کندل‌های روزانهٔ کاملاً بسته‌شده‌ای استفاده کند که سامانهٔ آموزش/تحلیل کندل‌های روز قبل ارائه می‌کند؛ اما دو نوع شاهد جدا نگه داشته شوند:

- شاهد ساختاری کندل: OHLC، بدنه، سایه‌ها و محل بسته‌شدن.
- شاهد فعالیت بازار: base volume، quote volume و نسبت آن‌ها به baseline قبلی.

یک کندل واحد می‌تواند منبع چند ویژگی باشد؛ این به معنی چند رأی مستقل نیست. در امتیازدهی نهایی، خانوادهٔ شواهد حجم/فعالیت فقط یک‌بار وزن می‌گیرد و هم‌پوشانی با درس ۲ و تحلیل کندل‌های روز قبل با شناسهٔ منبع/ویژگی کنترل می‌شود.

برای هر رکورد شواهد باید instrument، exchange، market type، timeframe، candle open/close timestamps، observed_at، volume unit، quote currency، baseline window و source provenance ثبت شود. اگر یکی از این موارد برای مقایسه لازم است و موجود نیست، خروجی باید محدود یا UNKNOWN بماند.

این درس به‌تنهایی حق تولید APPROVE/REJECT یا نمرهٔ سودآوری ندارد. مقدار `score` در کد فعلی null است و باید همین‌طور باقی بماند تا معیار امتیازدهی، کالیبراسیون و آزمون خارج از نمونه معتبر شوند.

## ۷. تست‌های موجود در مخزن

در `tests/test_storm_genesis_foundation.py` موارد زیر برای تابع درس ۴ وجود دارند:

- `test_volume_quality_uses_prior_only_baseline`: baseline فقط از کندل‌های قبل ساخته می‌شود.
- `test_volume_quality_does_not_invent_quote_volume_or_depth`: نبود quote volume و depth به null تبدیل می‌شود و داده ساخته نمی‌شود.
- `test_volume_quality_detects_descriptive_price_volume_divergence`: واگرایی قیمت/حجم فقط به‌صورت توصیفی تشخیص داده می‌شود.

تست رگرسیون اضافه‌شده و اجراشده:

- `test_volume_quality_rejects_negative_liquidity_observations`: spread منفی و bid depth منفی را از شواهد حذف می‌کند و نام فیلدهای نامعتبر را گزارش می‌دهد.

تست‌های تکمیلی لازم برای پذیرش کامل:

- baseline_window کمتر از ۲ و نوع ورودی نامعتبر رد شود.
- median حجم قبلی صفر باشد و relative_volume برابر null بماند.
- حجم کندل قبلی صفر باشد و volume_change برابر null بماند.
- quote volume ناقص یا نامعتبر به‌صورت fail-closed مدیریت شود.
- spread منفی و عمق منفی نباید به‌عنوان شاهد معتبر وارد شوند؛ این باگ با تابع اعتبارسنجی ورودی‌های اختیاری اصلاح شد و در `invalid_liquidity_fields` گزارش می‌شود.
- عمق دو سمت صفر باشد و imbalance null بماند.
- عدم‌توازن عمق در حالت‌های bid-dominant و ask-dominant با محاسبهٔ دستی تطبیق داده شود.
- ترتیب زمانی و فاصلهٔ کندل‌ها پیش از تحلیل اعتبارسنجی شود.
- دادهٔ stale یا snapshot غیرهم‌زمان وارد تصمیم نشود.
- score همیشه null و هیچ trade instruction تولید نشود.

فرمان اجرای تست مرجع:

\`\`\`bash
python -m pytest -q tests/test_storm_genesis_foundation.py
\`\`\`

## ۸. منابع مرجع

- SEC, *Access to Capital and Market Liquidity Study*: دسته‌بندی سنجه‌های فعالیت معاملاتی، هزینهٔ معامله و عرضهٔ نقدشوندگی/عمق دفتر سفارش.
- IMF, *Market Liquidity—Resilient or Fleeting?*: تفاوت turnover به‌عنوان فعالیت معاملاتی با spread و depth به‌عنوان ابعاد دیگر نقدشوندگی.
- Sarr & Lybek / IMF, *Measuring Liquidity in Financial Markets*: ابعاد tightness، immediacy، depth، breadth و resiliency و این اصل که یک سنجه برای تمام بازارها کافی نیست.

## ۹. چک‌لیست پذیرش

- [x] تابع واقعی و امضای آن از سورس استخراج شد.
- [x] فرمول‌های پیاده‌سازی‌شده با کد تطبیق داده شدند.
- [x] محدودیت‌های OHLCV و نبود دادهٔ ساختگی مستند شد.
- [x] اتصال مفهومی به کندل‌های روزهای قبل و جلوگیری از دوباره‌شماری ثبت شد.
- [x] اعتبارسنجی non-negative بودن spread/depth در کد تقویت و با تست رگرسیون بررسی شد.
- [ ] provenance، هم‌زمانی snapshot و سازگاری instrument/exchange در کد بالادست تضمین شود.
- [x] تست رگرسیون ورودی نقدشوندگی منفی نوشته و در GitHub Actions اجرا شد.
- [x] مجموعهٔ ۳ فایل تست Genesis در Python 3.11 اجرا شد: 55 passed در 0.14s (run `46196018228`).
- [ ] سایر تست‌های مرزی فهرست‌شده هنوز نوشته/اجرا نشده‌اند.
- [ ] evidence adapter مشترک Genesis پس از ممیزی درس‌های پایه تثبیت شود.


## نتیجهٔ ممیزی اجرایی تکمیلی درس ۴

سه ورودی مرزی اصلاح شد:

1. baseline_window باید integer و حداقل ۲ باشد؛ ورودی اعشاری یا boolean با invalid_request رد می‌شود.
2. quote_volume منفی به‌عنوان شاهد نامعتبر به None تبدیل می‌شود؛ مقدار منفی دیگر در latest quote volume یا نسبت حجم مظنه وارد نمی‌شود. ردیف همچنان می‌تواند برای base volume معتبر بماند.
3. کنترل منفی بودن spread و depth که در اصلاح قبلی اضافه شده بود، حفظ شد.

تست‌های رگرسیون جدید: test_volume_quality_rejects_non_integer_baseline_window_without_crashing و test_volume_quality_does_not_use_negative_quote_volume.

آخرین اجرای یکپارچهٔ GitHub Actions با Python 3.11.18: **65 passed** در 0.13 ثانیه، run 46196573243. provenance، هم‌زمانی snapshot و واحدهای volume هنوز باید در لایهٔ بالادست تضمین شوند.


کنترل نوع baseline_window فقط در تابع مستقل نیست؛ run_foundation نیز قبل از تبدیل ورودی به int، نوع و حداقل مقدار را بررسی می‌کند تا مقدار اعشاری به‌صورت خاموش truncate نشود.


## ممیزی تکمیلی: منشأ و تازگی snapshot نقدشوندگی

مقادیر spread و bid/ask depth فقط وقتی وارد خروجی می‌شوند که liquidity_evidence دارای source غیرخالی، instrument_identity_key منطبق، timestamp_ms و received_at_ms معتبر باشد. زمان snapshot نباید آینده باشد، زمان دریافت نباید از زمان مشاهدهٔ موتور جلوتر باشد یا پیش از زمان snapshot قرار بگیرد، و سن snapshot نباید از max_liquidity_age_ms عبور کند.

وضعیت‌های رد شامل missing، missing_context، invalid_metadata، instrument_mismatch، future، receive_time_future، clock_inconsistent و stale هستند. در همهٔ این حالت‌ها مقادیر نقدشوندگی None می‌مانند و وارد محاسبات نمی‌شوند.

مرز اعتماد: liquidity_provenance_status=validated فقط سازگاری ساختاری metadata خوداظهاری‌شده را تأیید می‌کند؛ امضای رمزنگاری‌شده یا اصالت واقعی provider را اثبات نمی‌کند. این اعتبارسنجی اکنون در run_foundation نیز با هویت instrument و زمان مشاهده اعمال می‌شود.


## آخرین تأیید اجرایی

مجموعهٔ تست‌های درس‌های ۱ تا ۵ و ماژول context در Python 3.11.18 با نتیجهٔ **79 passed in 0.21s** اجرا شد؛ run **46198687305**. وضعیت provenance برابر validated فقط سازگاری ساختاری metadata خوداظهاری را نشان می‌دهد، نه اصالت رمزنگاری‌شدهٔ منبع.


## آخرین اجرای ممیزی

اجرای مجموعهٔ سه‌فایلی GitHub Actions با Python 3.11.18: **84 passed in 0.20s**، run **46198777136**، روی commit نهایی تست **3fed1830dee548dcf7d8654366de8fd411e7fe2c** و HEAD فعلی main **0b5e7af6284b3962f592ead8c5175fd718b73734**. لینک: https://github.com/saeidroo/Sang/actions/runs/46198777136


## ممیزی تکمیلی: ترتیب زمانی یکنواخت و مقیاس عددی

وقتی دادهٔ زمان‌دار وارد تابع می‌شود، timestampها باید از یک semantics یکنواخت انتخاب شوند: اگر close_time در بخشی از ردیف‌ها وجود داشته باشد، وجود آن برای همهٔ ردیف‌ها الزامی است؛ در غیر این صورت استفادهٔ یکپارچه از open_time مجاز است. ترتیب باید اکیداً افزایشی باشد. نسبت‌های حجم/قیمت که از محدودهٔ float خارج شوند به null تبدیل می‌شوند و در `invalid_numeric_outputs` ثبت می‌شوند. Depth imbalance با مقیاس‌بندی عددی محاسبه می‌شود تا جمع دو عمق بزرگ سرریز نکند.


## آخرین تأیید اجرایی ممیزی درس‌های ۱ تا ۵

GitHub Actions با Python 3.11.18: **108 passed in 0.22s**، run **46199559533**، لینک: https://github.com/saeidroo/Sang/actions/runs/46199559533

این اجرا سه فایل تست مشخص workflow را اجرا کرده است؛ به معنی تست کامل برنامه، اتصال Radar/UI، یا اصالت provider نیست.


## ثبت ممیزی نهایی این مرحله — ۲۹ نوامبر ۲۰۲۶

خط لولهٔ `run_foundation` اکنون کل شیء normalized را به `analyze_volume_quality` می‌دهد، نه فقط فهرست کندل‌ها؛ در نتیجه کیفیت و محدودیت‌های normalizer در درس ۴ گم نمی‌شوند:

- اگر normalizer شکاف زمانی گزارش کند، درس ۴ با `invalid_data / upstream_candle_gap` متوقف می‌شود.
- اگر منبع `partial` باشد ولی شکاف زمانی نداشته باشد، وضعیت `partial` در خروجی درس ۴ حفظ می‌شود.
- ورودی زمان‌دار که یکی از کندل‌هایش از اعتبارسنجی مقدار عبور نکند، دیگر با حذف خاموش آن ردیف ادامه نمی‌دهد و با `timestamped_bar_failed_value_validation` رد می‌شود.
- ورودی legacy بدون timestamp همچنان ممکن است برای سازگاری محاسبه شود، اما `time_order_verified=false` باقی می‌ماند.

تست pipeline اکنون صریحاً بررسی می‌کند که وجود gap در normalizer، خروجی درس ۴ را نیز fail-closed کند.

آخرین اجرای GitHub Actions: **113 passed in 0.29s**، Python 3.11.18، run **46199772562**. لینک: https://github.com/saeidroo/Sang/actions/runs/46199772562


## ممیزی تکمیلی: رد state نامعتبر و محاسبهٔ امن واگرایی

analyze_volume_quality و resample_ohlcv فقط stateهای شناخته‌شدهٔ normalizer را می‌پذیرند؛ state ناشناخته دیگر به‌طور ضمنی به خروجی available/partial تبدیل نمی‌شود. خط لوله شیء کامل normalized را به lesson 4 می‌دهد؛ gap زمانی upstream مانع تحلیل حجم می‌شود و وضعیت partial بدون gap در خروجی محفوظ می‌ماند.

اگر محاسبهٔ بازده قیمت در درس ۴ به‌علت overflow unavailable شود، تابع واگرایی دیگر مقدار null را با صفر مقایسه نمی‌کند؛ price_volume_divergence null می‌ماند و نام metric در invalid_numeric_outputs ثبت می‌شود.

## آخرین اجرای تأییدشده

GitHub Actions با Python 3.11.18: **131 passed in 0.30s**، run **46200509529**. لینک: https://github.com/saeidroo/Sang/actions/runs/46200509529


## قرارداد نهایی کیفیت حجم و baseline

- اگر ورودی، شیء normalizer باشد، status، gapها و شمارنده‌های rejected آن اعتبارسنجی می‌شوند. status برابر available در کنار gap یا rejected غیرصفر ناسازگار است و رد می‌شود؛ gap upstream نیز محاسبهٔ حجم را متوقف می‌کند.
- baseline فقط از کندل‌های پیش از کندل جاری ساخته می‌شود. تعداد نمونهٔ واقعی در `baseline_sample_count` و کفایت پنجره در `baseline_complete` می‌آید. baseline کوتاه به‌صورت partial شفاف می‌ماند، نه اینکه کامل فرض شود.
- baseline حجم مظنه مستقل است: `quote_baseline_sample_count` و `quote_baseline_complete` نشان می‌دهند برای نسبت حجم مظنه چند مشاهدهٔ معتبر در دسترس بوده است.
- دادهٔ زمان‌دار باید order و interval ثابت را ثابت کند؛ شواهد raw فاقد close time/interval/observation proof، partial می‌مانند. خروجی بدون timestamp نیز هرگز ادعای time-order یا closed-bar verification نمی‌کند.
- اگر قیمت/حجم برای محاسبهٔ بازده نسبی به علت overflow نامعتبر شود، واگرایی قیمت/حجم null می‌ماند و مقایسهٔ null با صفر انجام نمی‌شود.
- provenance نقدشوندگی، سازگاری metadata خوداظهاری را کنترل می‌کند؛ این بررسی به‌تنهایی امضای provider یا اصالت رمزنگاری‌شدهٔ منبع را اثبات نمی‌کند.


## ممیزی نهایی اجرایی درس‌های ۱ تا ۵ — ۲۹ نوامبر ۲۰۲۶

اجرای GitHub Actions با Python 3.11.18: **156 passed in 0.34s**. Run: [46240219050](https://github.com/saeidroo/Sang/actions/runs/46240219050). Commit تست: `1fa81d766999faa77e05a834fae12c64fdfa8d2d`.

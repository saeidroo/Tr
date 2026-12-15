# درس ۶ — رژیم نوسان بازار (Volatility Regime)

> وضعیت: مستند بر مبنای پیاده‌سازی واقعی شاخهٔ main.
> کد مرجع: `backend/learning/storm_genesis_context.py`
> تابع واقعی: `analyze_volatility_regime(bars, observed_at_ms, atr_period=14, history_period=60)`
> ماهیت خروجی: توصیفی، read-only و بدون جهت‌دهی معامله.

## ۱. هدف درس

اندازه‌گیری شدت نوسان فعلی نسبت به سابقهٔ همان ابزار، با دو دید مکمل:
- دامنهٔ حرکت قیمت با True Range و ATR نرمال‌شده بر قیمت.
- پراکندگی بازده‌های لگاریتمی با realized volatility.

این درس نمی‌گوید بازار صعودی است یا نزولی. نوسان، اندازهٔ حرکت را توصیف می‌کند نه جهت آن.

## ۲. قرارداد ورودی

- `bars`: آرایه‌ای از کندل‌ها با `open`، `high`، `low`، `close` و `close_time_ms`.
- `observed_at_ms`: زمان برش اطلاعات (timestamp میلی‌ثانیه).
- `atr_period`: تعداد بازه‌های True Range برای ATR؛ پیش‌فرض ۱۴ و حداقل ۲.
- `history_period`: طول تاریخ برای realized volatility و پنجرهٔ مرجع؛ پیش‌فرض ۶۰ و نباید از atr_period کوچک‌تر باشد.
- `expected_interval_ms`: اجباری؛ فاصلهٔ مثبت و صحیح مورد انتظار بین close timestampهای متوالی. بدون این پارامتر، تابع `invalid_request` می‌دهد.

فقط کندل‌هایی وارد محاسبه می‌شوند که `close_time_ms <= observed_at_ms` باشد. کندل‌های آینده کنار گذاشته و در `quality.future_rows_excluded` شمرده می‌شوند. ترتیب close timestampها باید اکیداً صعودی و فاصلهٔ هر دو timestamp متوالی دقیقاً برابر `expected_interval_ms` باشد. duplicate، ترتیب نامعتبر، gap یا interval نامنظم باعث `invalid_data` می‌شود.

کندل بسته‌شدهٔ معیوب یا OHLC نامعتبر نیز کل محاسبه را با `invalid_data` متوقف می‌کند؛ تابع آن‌ها را بی‌صدا حذف یا مرتب‌سازی/جایگزین نمی‌کند. تعداد accepted، future و rejected در بخش `quality` گزارش می‌شود.


## ۳. محاسبات واقعی کد

### ۳.۱. True Range

برای هر دو کندل متوالی:

\[
TR_t = max(H_t-L_t, |H_t-C_{t-1}|, |L_t-C_{t-1}|)
\]

این تعریف حرکت بین بسته‌شدن قبلی و دامنهٔ کندل جدید را هم لحاظ می‌کند؛ بنابراین gapها صرفاً با High-Low سنجیده نمی‌شوند. این فرمول با تعریف متداول ATR هم‌خوان است. منابع: ICE و مستندات بستهٔ آماری TTR. 

### ۳.۲. ATR در پیاده‌سازی فعلی

کد فعلی میانگین سادهٔ آخرین `atr_period` مقدار TR را می‌گیرد:

\[
ATR_t = \frac{1}{N}\sum_{j=0}^{N-1}TR_{t-j}
\]

و سپس آن را بر آخرین Close تقسیم می‌کند:

\[
ATR\%_t = \frac{ATR_t}{C_t}
\]

این نسخه دقیقاً Wilder-smoothed ATR نیست؛ در فرمول Wilder، مقدار بعدی با بازگشت هموارشده محاسبه می‌شود. بنابراین نباید خروجی این تابع را بدون بررسی با ATR پلتفرم‌هایی که Wilder smoothing دارند برابر فرض کرد.

### ۳.۳. Realized volatility

بازده لگاریتمی هر جفت Close متوالی:

\[
r_t = ln(C_t/C_{t-1})
\]

سپس انحراف معیار نمونه‌ای آخرین `history_period` بازده معتبر محاسبه می‌شود:

\[
RV_t = stdev(r_{t-k+1},\ldots,r_t)
\]

کد فعلی annualization با ضریب ریشهٔ تعداد دوره‌ها انجام نمی‌دهد؛ خروجی در مقیاس هر بازه است. برای مقایسهٔ تایم‌فریم‌ها نباید آن را بدون هم‌مقیاس‌سازی مقایسه کرد.

### ۳.۴. مرزهای رژیم

کد برای تاریخچه، ATR%های rolling را می‌سازد و در صورت داشتن حداقل ۱۰ مشاهدهٔ ATR% تاریخیِ قبلی (بدون احتساب ATR% جاری)، صدک‌های تجربی ۲۵ و ۷۵ را استخراج می‌کند:

- `low`: ATR% جاری کمتر یا مساوی مرز ۲۵ درصد.
- `high`: ATR% جاری بیشتر یا مساوی مرز ۷۵ درصد.
- `normal`: بین دو مرز.
- `unknown`: تاریخچهٔ rolling کافی نیست یا ATR% قابل محاسبه نیست.

این مرزها پارامترهای ثابت بازار نیستند؛ نسبت به توزیع پنجرهٔ تاریخی همان ابزار و همان interval تعریف می‌شوند. ATR% جاری از توزیع مرجع حذف می‌شود تا مشاهده‌ای که قرار است طبقه‌بندی شود، آستانهٔ خودش را جابه‌جا نکند. فقط ATR%های قبلی (تا history_period مقدار) وارد q25/q75 می‌شوند.

## ۴. خروجی واقعی

خروجی شامل:
- `version` و `lesson=6`
- `status`: `available`، `insufficient_data`، `insufficient_history`، `invalid_request`، `invalid_input`، `invalid_data` یا `invalid_numeric_output`
- `sample_size`: تعداد کندل‌های بسته‌شدهٔ معتبر پس از بررسی کیفیت داده و interval
- `atr`: میانگین سادهٔ True Range در واحد قیمت
- `atr_pct`: ATR تقسیم بر آخرین Close
- `realized_volatility`: انحراف معیار نمونه‌ای بازده‌های لگاریتمی
- `regime`: `low`، `normal`، `high` یا `unknown`
- `expected_interval_ms`، `rolling_reference_count`، `regime_q25` و `regime_q75`
- `quality`: تعداد کندل‌های ورودی/پذیرفته‌شده، آینده‌های کنارگذاشته‌شده، ردیف‌های ردشده، زمان مشاهده و وضعیت interval
- `directional_implication = "none"`
- `score = None`

وجود `status=available` به‌تنهایی به معنی کیفیت عالی داده یا سیگنال معاملاتی نیست.

## ۵. تفسیر عملی برای Genesis

- نوسان پایین: دامنهٔ حرکت اخیر نسبت به سابقه کوچک است؛ به‌تنهایی نشانهٔ شکست قریب‌الوقوع نیست.
- نوسان عادی: شدت حرکت در محدودهٔ میانی تاریخچهٔ محاسبه‌شده است.
- نوسان بالا: دامنهٔ حرکت نسبت به تاریخچه بزرگ است؛ جهت حرکت از این برچسب استخراج نمی‌شود.
- تاریخچه ناکافی: Genesis باید این حوزه را نامشخص نگه دارد و از ساختن امتیاز خودداری کند.

در کنار کندل‌های روزهای قبل:
- فقط کندل روزانهٔ کاملاً بسته‌شده می‌تواند وارد تاریخچه شود.
- الگوی کندلی و رژیم نوسان دو نوع شواهد متفاوت‌اند؛ یکسان‌سازی یا دوباره‌شماری مجاز نیست.
- تغییر ATR% می‌تواند زمینهٔ شدت حرکت را بدهد، اما به‌تنهایی تأیید الگوی کندلی یا شکست ساختار نیست.
- برای ترکیب تایم‌فریم‌ها، هر ویژگی باید timeframe و زمان مشاهدهٔ مستقل داشته باشد.

## ۶. محدودیت‌ها و موارد نیازمند ممیزی

1. ATR تابع از میانگین سادهٔ TR استفاده می‌کند، نه Wilder smoothing.
2. realized volatility سالانه‌سازی نشده و به مقیاس تایم‌فریم وابسته است.
3. `history_period` سقف تعداد بازده‌های RV و تعداد ATR%های قبلی برای percentileها است؛ مرجع رژیم دست‌کم به ۱۰ مشاهدهٔ قبلی نیاز دارد.
4. interval اجباری است؛ فاصلهٔ نامنظم، gap، duplicate و ترتیب نامعتبر باعث رد کل محاسبه می‌شود.
5. ردیف بسته‌شدهٔ معیوب به‌صورت fail-closed رد می‌شود؛ ردیف آینده فقط با شمارندهٔ جداگانه از دید برش زمانی کنار گذاشته می‌شود.
6. percentileها تجربی، مبتنی بر پنجره‌های هم‌پوشان و وابسته به بازهٔ تاریخی‌اند؛ آستانهٔ پیش‌بینی یا کالیبراسیون سود نیستند.
7. مرزهای percentile با نمونهٔ محدود و رژیم‌های ساختاری متغیر ناپایدارند.
8. این تابع جهش آینده، پیش‌بینی نوسان، جهت بازار یا احتمال سود را برآورد نمی‌کند.

## ۷. تست‌های موجود در مخزن

در `tests/test_storm_genesis_context.py` تست‌های زیر موجودند:
- `test_volatility_requires_sufficient_history`
- `test_volatility_is_descriptive_and_has_no_direction`
- `test_volatility_excludes_future_bars`
- `test_volatility_rejects_invalid_parameters`

تست‌های تکمیلی شامل interval اجباری، duplicate/ترتیب نامعتبر، فاصلهٔ نامنظم، OHLC معیوب، True Range دقیق، SMA-ATR، RV غیرسالانه، مرجع percentile قبلی، حداقل ده مرجع و طبقه‌بندی low/normal/high هستند. تست تاریخی مستقل در `tests/test_storm_genesis_lesson6_historical.py` آرشیوهای checksum-verified BTCUSDT و ETHUSDT را در روزانه، ساعتی و ۱۵ دقیقه‌ای بررسی می‌کند.

### پوشش تست تکمیلی انجام‌شده
- محاسبهٔ عددی TR در gap صعودی و نزولی؛ SMA-ATR و RV غیرسالانه.
- کنترل q25/q75 با مرجع تاریخی قبلی، حداقل ۱۰ مقدار قبلی و آزمون تغییر ATR% جاری بدون تغییر آستانه‌های تاریخی.
- طبقه‌بندی low/normal/high با دادهٔ کنترل‌شده؛ مرزهای نامعتبر، تاریخچه ناکافی، interval اجباری و عدم استفاده از دادهٔ آینده.
- interval نامنظم، timestamp تکراری/نامرتب، OHLC معیوب و ادغام read-only در `run_context`.
- آرشیوهای checksum-verified BTC/ETH روزانه، ساعتی و ۱۵ دقیقه‌ای به‌علاوهٔ آزمون prefix-invariance.
فرمان اجرای تست:

\`\`\`bash
python -m pytest -q tests/test_storm_genesis_context.py -k volatility
\`\`\`

## ۸. اتصال به خط لولهٔ Genesis

`run_context(payload)` درس ۶ را در بخش `lessons["6"]` اجرا می‌کند. قرارداد بالادستی read-only و shadow-only است:
- `radar_mutation=False`
- `real_orders_enabled=False`
- `score_1_to_10=None`
- `verdict="NOT_EVALUATED"`

پس خروجی درس ۶ فقط evidence توصیفی برای ارزیابی بعدی است و خودش حق تأیید یا رد نامزد رادار را ندارد. مدل پایهٔ ۱۳ ویژگی نیز نباید با این درس تغییر کند.

## ۹. چک‌لیست پذیرش

- [x] تابع واقعی و پارامترهای پیش‌فرض از سورس استخراج شد.
- [x] فرمول True Range، ATR% و realized volatility مستند شد.
- [x] روش طبقه‌بندی percentile مطابق کد ثبت شد.
- [x] فیلتر زمانی و عدم استفاده از کندل آینده ثبت شد.
- [x] محدودیت ATR ساده در برابر Wilder smoothing مشخص شد.
- [x] تست‌های موجود شناسایی شدند.
- [x] اجرای تست‌های واحد و تاریخی در GitHub Actions ثبت شد.
- [x] تست‌های عددی و مرزی تکمیلی اضافه شدند.
- [x] فاصلهٔ زمانی اجباری، duplicate و ردیف معیوب به‌صورت fail-closed کنترل شدند.
- [ ] پس از ممیزی درس‌های ۱ تا ۱۰، قرارداد evidence و کالیبراسیون امتیاز نهایی طراحی شود.

## ۱۰. منابع

- ICE, *Average True Range*: تعریف True Range و کاربرد ATR برای سنجش شدت نوسان.
- TTR package documentation: تعریف TR و ATR و وابستگی به High-Low-Close.
- Fidelity, *Average True Range*: ATR به‌عنوان سنجهٔ دامنهٔ نوسان، نه جهت حرکت.


## بازنگری اجرایی و تست‌شده — ۲۹ نوامبر ۲۰۲۶

تابع واقعی درس ۶ در نسخه storm-genesis-context-v2 سخت‌گیرانه‌تر شد.

### قرارداد ورودی
- هر کندل باید close_time_ms مثبت، صحیح و حداکثر برابر observed_at_ms داشته باشد.
- OHLC باید مثبت و از نظر ترتیب High/Low معتبر باشد. Volume در صورت ارائه باید finite و غیرمنفی باشد.
- timestampها باید در ترتیب ورودی اکیداً صعودی و یکتا باشند. مرتب‌سازی خودکار و جایگزینی ردیف تکراری انجام نمی‌شود.
- atr_period و history_period باید عدد صحیح معتبر و غیر Boolean باشند؛ atr_period حداقل ۲ و history_period حداقل برابر آن است.
- `expected_interval_ms` اکنون اجباری است؛ فاصلهٔ close timestampها باید دقیقاً با interval داده‌شده برابر باشد. در نبود interval، درس ۶ `invalid_request` می‌دهد.
- ردیف بسته‌شدهٔ نامعتبر موجب invalid_data می‌شود؛ کندل آینده فقط از محاسبه کنار گذاشته شده و تعداد آن در quality گزارش می‌شود.

### محاسبات واقعی
True Range از سه مقدار High-Low، فاصلهٔ High تا Close قبلی و فاصلهٔ Low تا Close قبلی ساخته می‌شود. ATR از میانگین سادهٔ آخرین دوره‌های True Range به دست می‌آید؛ این نسخه Wilder smoothing نیست و در atr_method با عنوان simple_moving_average_true_range مشخص می‌شود.

Realized volatility انحراف معیار نمونه‌ای بازده‌های لگاریتمی در آخرین history_period بازده است. مقدار annualized نیست و برای مقایسهٔ تایم‌فریم‌های مختلف باید هم‌مقیاس‌سازی شود.

مرزهای رژیم از صدک‌های خطی ۲۵ و ۷۵ ATR درصدی rolling ساخته می‌شوند. آخرین ATR% از توزیع مرجع حذف می‌شود؛ حداقل ۱۰ مشاهدهٔ تاریخی قبلی لازم است.

### خروجی و ایمنی
خروجی quality شامل تعداد ورودی، تعداد کندل‌های پذیرفته‌شده، کندل‌های آیندهٔ حذف‌شده، شمارنده‌های ردشدن، زمان مشاهده و وضعیت اعتبار interval است. همهٔ مسیرها score برابر None و directional_implication برابر none را حفظ می‌کنند.

### تست‌های افزوده‌شده
- test_volatility_rejects_boolean_and_fractional_parameters
- test_volatility_rejects_duplicate_and_unsorted_close_timestamps
- test_volatility_checks_explicit_interval_spacing
- test_volatility_reports_exact_simple_atr_and_unannualized_rv
- test_volatility_does_not_silently_drop_invalid_closed_candles

اجرای مجموعهٔ یکپارچهٔ سه‌فایلی Genesis در GitHub Actions در run 46240959361 با نتیجهٔ 189 passed in 0.45s موفق شد.


## ممیزی تکمیلی درس ۶ — ۳۰ نوامبر ۲۰۲۶

### اصلاح مهم در تعیین رژیم
در ممیزی محاسبات مشخص شد ATR% آخرین کندل، علاوه بر اینکه باید طبقه‌بندی شود، در نسخهٔ قبلی داخل توزیع مرجع percentile نیز قرار می‌گرفت. این خودمرجع‌سازی می‌توانست مرزهای q25/q75 را به‌وسیلهٔ همان مشاهدهٔ جاری جابه‌جا کند. اصلاح شد: `historical_reference = rolling_atr_pct[:-1][-history_n:]`؛ فقط ATR%های قبلی در q25/q75 وارد می‌شوند و حداقل ۱۰ مشاهدهٔ قبلی لازم است. تست رگرسیون با تغییر دامنهٔ آخرین کندل ثابت می‌کند q25/q75 تاریخی تغییر نمی‌کنند.

### سخت‌گیری زمانی
`expected_interval_ms` اکنون برای درس ۶ اجباری است. اگر interval معلوم نباشد، خروجی `invalid_request` و regime برابر unknown خواهد بود. duplicate، ترتیب timestamp نامعتبر، gap و interval نامنظم نیز fail-closed هستند. `run_context` همان interval را از payload دریافت می‌کند؛ نبود آن به معنی نبود evidence معتبر برای درس ۶ است.

### تست‌ها و پوشش داده
تست‌های افزوده‌شده علاوه بر edge caseها، سه وضعیت low/normal/high، کفایت ۹ در برابر ۱۰ مرجع قبلی، محاسبهٔ True Range در gap صعودی و نزولی، عدم نشت دادهٔ آینده و عدم خودمرجع‌سازی percentile را بررسی می‌کنند.

تست تاریخی مستقل از آرشیوهای رسمی Binance با checksum در workflow:
- BTCUSDT و ETHUSDT، دادهٔ روزانهٔ سال ۲۰۲۳.
- BTCUSDT و ETHUSDT، دادهٔ ساعتی ماه‌های مه و ژوئن ۲۰۲۲.
- BTCUSDT و ETHUSDT، دادهٔ ۱۵ دقیقه‌ای ماه‌های مه و ژوئن ۲۰۲۲.
- آزمون prefix-invariance: افزودن یا تغییر داده‌های بعد از cutoff نباید خروجی برش تاریخی قبلی را تغییر دهد.

### مرزهای صریح
ATR از SMA روی True Range استفاده می‌کند، نه Wilder smoothing. Realized volatility سالانه‌سازی نشده است. regime فقط شدت نوسان نسبت به مرجع قبلی همان interval را توصیف می‌کند و هیچ جهت، پیش‌بینی جهش یا احتمال سود نمی‌دهد. آرشیوهای این مرحله برای BTC و ETH هستند؛ آزمون اختصاصی ICP هنوز انجام نشده است.

## نتیجهٔ ممیزی نهایی و ثبت نمره — ۳۰ نوامبر ۲۰۲۶

**درس ۶: ۱۰ از ۱۰ — approved**

| معیار ارزیابی | نمره |
|---|---:|
| محدوده، فرمول‌ها و قرارداد خروجی | ۲ از ۲ |
| بازبینی پیاده‌سازی و کنترل‌های point-in-time / fail-closed | ۲ از ۲ |
| تست‌های عددی، مرزی و رگرسیون | ۲ از ۲ |
| اعتبارسنجی آرشیوی روزانه، ساعتی و ۱۵ دقیقه‌ای | ۲ از ۲ |
| اتصال read-only به context و نبود اثر معاملاتی | ۲ از ۲ |
| **مجموع** | **۱۰ از ۱۰** |

### شواهد نهایی GitHub Actions
- Foundation با آرشیوهای تاریخی و تست‌های Lesson 6: **265 passed**، run `46389582131`، commit `d283d9b51b2751124c1e10f9370262e8422e9a8b`.
- Genesis suite نهایی: **447 passed, 17 skipped**، run `46390069334`، commit `3bc6ce58b7988c0b255b966d2dc701b50a7bb0cc`.
- ZIP Audit: موفق، run `46390069395`، commit `3bc6ce58b7988c0b255b966d2dc701b50a7bb0cc`.

۱۷ تست skip‌شده مربوط به تست‌های وابسته به آرشیوهایی هستند که در workflow واحد Genesis provision نشده‌اند؛ آرشیوهای اختصاصی Lesson 6 در workflow مجزای Foundation دانلود، checksum-verify و اجرا شدند.

نمره، کیفیت پیاده‌سازی و ممیزی را اندازه می‌گیرد، نه دقت پیش‌بینی، احتمال سود یا مجوز معامله. محدودیت‌های ATR ساده، RV غیرسالانه و نبود تست اختصاصی ICP همچنان شفاف ثبت شده‌اند.

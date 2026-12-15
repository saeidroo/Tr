# درس ۱۱ — همبستگی بازار و ارتباط بین دارایی‌ها (Market Correlation & Cross-Asset Relationships)

> وضعیت فعلی: **کد اجرایی و تست رگرسیون درس ۱۱ اضافه شده است.**
> تابع: `analyze_market_correlation` در `backend/learning/storm_genesis_advanced.py`.
> اتصال: `run_advanced(payload)` ← `lessons["11"]`؛ و اجرای نهایی با `run_full_genesis_evidence`.
> امتیاز درس: `None`؛ correlation علت‌ومعلول یا استقلال آماری را ثابت نمی‌کند؛ verdict نهایی هنوز UNKNOWN است.

## ۱. هدف درس

این درس مشخص می‌کند حرکت یک ارز تا چه اندازه با BTC، ETH یا سایر دارایی‌ها همراه است و آیا چند نامزد Radar واقعاً شواهد مستقل دارند یا همگی یک ریسک مشترک را تکرار می‌کنند.

اگر BTC رشد کند و چند آلت‌کوین هم رشد کنند، نباید این هم‌حرکتی را به‌صورت چند تأیید مستقل در Genesis شمرد. همبستگی بالا به معنی علت‌ومعلول، پیش‌بینی‌پذیری یا یکسان بودن ریسک نیست.

## ۲. قیمت خام را همبسته نکن؛ بازده هم‌تراز بساز

برای دارایی (i)، بازده لگاریتمی در زمان (t):

\[
r_{i,t}=\ln\left(\frac{P_{i,t}}{P_{i,t-1}}\right)
\]

یا بازده ساده:

\[
R_{i,t}=\frac{P_{i,t}-P_{i,t-1}}{P_{i,t-1}}
\]

برای تحلیل وابستگی، باید بازده‌ها با افق یکسان ساخته شوند؛ مثلاً close روزانه به close روزانه، نه بازده روزانه BTC در کنار بازده ساعتی آلت‌کوین.

شرایط لازم:
- فقط کندل‌های کاملاً بسته‌شده؛
- timestamp و timezone یکسان و مشخص؛
- quote currency و بازار قابل مقایسه؛
- دادهٔ missing نباید با صفر پر شود؛
- بازده‌های دو دارایی باید بر اساس timestamp مشترک join شوند؛
- قیمت‌های آینده یا کندل باز نباید وارد پنجره شوند.

## ۳. Pearson Correlation

برای دو سری بازده (X) و (Y):

\[
\rho_{X,Y}=\frac{Cov(X,Y)}{\sigma_X\sigma_Y}
\]

دامنهٔ مقدار از -۱ تا +۱ است:
- نزدیک +۱: رابطهٔ خطی مثبت قوی در نمونه؛
- نزدیک -۱: رابطهٔ خطی منفی قوی در نمونه؛
- نزدیک صفر: رابطهٔ خطی ضعیف در نمونه؛ نه لزوماً استقلال.

Pearson نسبت به outlier حساس است و روابط غیرخطی را به‌خوبی نشان نمی‌دهد. در بازار رمزارز، توزیع heavy-tail، تغییر رژیم و ناایستایی می‌توانند تفسیر correlation ساده را دشوار کنند. بنابراین یک مقدار ثابت کل تاریخ برای تصمیم جاری کافی نیست. پژوهش‌های بازار رمزارز هم این محدودیت‌ها را برجسته کرده‌اند. [۱][۲]

## ۴. Rolling Correlation

برای مشاهدهٔ تغییر وابستگی در طول زمان، ضریب همبستگی روی پنجرهٔ متحرک محاسبه می‌شود:

\[
\rho_t^{(W)}=Corr(r_{X,t-W+1:t},r_{Y,t-W+1:t})
\]

(W) تعداد مشاهدات هم‌تراز در پنجره است. پنجرهٔ کوتاه سریع‌تر واکنش نشان می‌دهد اما پرنوسان‌تر است؛ پنجرهٔ بلند پایدارتر است اما تغییر رژیم را دیرتر نشان می‌دهد.

**مشخصات طراحی پیشنهادی، نه قابلیت فعلی:** خروجی چند پنجرهٔ مستقل مثل ۳۰، ۹۰ و ۱۸۰ مشاهدهٔ روزانه را کنار هم نگه دارد؛ این اعداد باید با آزمون out-of-sample و افق کاربرد نهایی انتخاب شوند، نه به‌عنوان پارامتر قطعی از پیش تعیین‌شده.

برای هر ضریب باید این metadata ثبت شود:
- تعداد مشاهدات مشترک؛
- اولین و آخرین timestamp؛
- طول پنجره؛
- exchange/market و quote currency؛
- روش بازده؛
- درصد دادهٔ missing و قواعد حذف؛
- زمان محاسبه و نسخهٔ منبع.

اگر مشاهدات کافی نیست یا واریانس یکی از سری‌ها صفر است، نتیجه باید unavailable/null باشد؛ نه صفر ساختگی.

## ۵. Beta با Correlation یکی نیست

Beta حساسیت خطی بازده دارایی نسبت به دارایی مرجع است:

\[
\beta_{i,m}=\frac{Cov(r_i,r_m)}{Var(r_m)}
\]

در رگرسیون ساده:

\[
r_{i,t}=\alpha_i+\beta_{i,m}r_{m,t}+\epsilon_{i,t}
\]

Correlation شدت و جهت همراهی استانداردشده را می‌سنجد؛ Beta حساسیت مقیاس‌دار را نشان می‌دهد. دو دارایی می‌توانند correlation مشابه ولی beta متفاوت داشته باشند.

برای Genesis، BTC می‌تواند یک مرجع تحلیلی باشد؛ اما beta نسبت به BTC به معنی «وابستگی بنیادی» یا پیش‌بینی حرکت آینده نیست. اگر بازار مرجع، افق و واحد داده تغییر کند، beta نیز ممکن است تغییر کند.

## ۶. همبستگی خام در برابر وابستگی مستقل از عامل مشترک

فرض کن BTC عامل مشترک حرکت بازار باشد. همبستگی مستقیم دو آلت‌کوین ممکن است عمدتاً از حرکت مشترک BTC ناشی شود.

یک روش پژوهشی برای بررسی رابطهٔ باقی‌مانده:
1. بازده هر آلت‌کوین را روی بازده BTC (و در صورت توجیه، عوامل دیگر) رگرس کن.
2. residual هر رگرسیون را ذخیره کن.
3. correlation بین residualها را جدا از correlation خام گزارش کن.

\[
\epsilon_{i,t}=r_{i,t}-(\hat\alpha_i+\hat\beta_i r_{BTC,t})
\]

این تحلیل فقط در صورت نمونهٔ کافی، هم‌ترازی دقیق و مشخص بودن مدل معتبر است. residual correlation نیز «استقلال کامل» را اثبات نمی‌کند؛ فقط رابطهٔ خطی باقی‌مانده نسبت به عوامل واردشده را توصیف می‌کند.

## ۷. خطرهای تفسیری و آماری

- Correlation علت‌ومعلول نیست.
- Correlation نزدیک صفر، استقلال آماری را ثابت نمی‌کند.
- Correlation در دورهٔ آرام ممکن است در سقوط بازار تغییر کند؛ tail dependence و هم‌حرکتی در بحران جداگانه بررسی شوند.
- Pearson ممکن است با چند جهش شدید تغییر کند؛ Spearman می‌تواند مکمل رتبه‌ای باشد، نه جایگزین جادویی.
- آزمایش ده‌ها پنجره و جفت دارایی و انتخاب بهترین نتیجه باعث data snooping و multiple-testing bias می‌شود.
- داده‌های ناهم‌زمان، اختلاف ساعت close و بازارهای با نقدشوندگی کم می‌توانند correlation کاذب بسازند.
- stablecoinها، wrapped tokenها و توکن‌های دارای peg باید بر اساس ماهیت و بازارشان جداگانه طبقه‌بندی شوند.
- همبستگی تاریخی تضمین‌کنندهٔ همبستگی آینده نیست.

مطالعات بازار رمزارز از correlation متحرک و روش‌های مکمل مانند Spearman و DCCA برای بررسی وابستگی پویا استفاده می‌کنند؛ انتخاب روش باید با هدف و محدودیت داده سازگار باشد. [۲][۳]

## ۸. جلوگیری از دوباره‌شماری در Genesis

این درس باید در صورت پیاده‌سازی، نقش «عامل مشترک/وابستگی» داشته باشد، نه رأی مثبت مستقل برای هر دارایی.

قواعد لازم:
- حرکت BTC که قبلاً در درس‌های بازده، کندل و رژیم بازار دیده شده، دوباره به‌عنوان چند شاهد مستقل شمرده نشود.
- اگر چند نامزد Radar همبستگی بالایی دارند، سیستم آن‌ها را به‌عنوان cluster ریسک مشترک علامت‌گذاری کند؛ نه اینکه همه را چند تأیید مستقل تلقی کند.
- correlation بالا به‌تنهایی APPROVE یا REJECT ایجاد نکند.
- دادهٔ کم، timestamp نامتوازن یا coverage ناقص باید UNKNOWN بماند.
- درس ۱۱ نباید ترتیب، عضویت یا رتبهٔ Radar را تغییر دهد.
- این درس نباید مدل پایهٔ ۱۳ ویژگی را تغییر دهد؛ مسیر توسعه‌ای مستقل باشد.

## ۹. مشخصات پیاده‌سازی موردنیاز — هنوز در کد موجود نیست

پیش از ساخت تابع، قرارداد ورودی باید حداقل این موارد را تعیین کند:
- `symbol`, `benchmark_symbol`, `exchange`, `quote_currency`
- آرایهٔ قیمت‌های close روزانهٔ بسته‌شده یا بازده‌های از پیش محاسبه‌شده با منشأ قابل ردیابی
- `timestamp_ms`، `available_at_ms)، `observed_at_ms)
- افق بازده و تعداد پنجره
- سیاست missing data و حداقل تعداد مشاهدات
- نسخهٔ universe و حذف/اضافه‌شدن دارایی‌ها در تاریخ
- روش محاسبه: Pearson و در صورت نیاز Spearman؛ beta در خروجی مستقل
- قرارداد خروجی شامل status، sample_count، window، start/end time، coefficients و provenance

تابع پیشنهادی آینده باید pure/read-only باشد، score تولید نکند، و در `run_context` فقط پس از افزودن تست‌ها به‌عنوان lesson مستقل متصل شود. تا آن زمان کلید درس ۱۱ در runner وجود ندارد و نباید با دادهٔ ساختگی پر شود.

## ۱۰. تست‌های الزامی پیش از پذیرش کد

- سری‌های کاملاً هم‌جهت و خطی: Pearson نزدیک +۱.
- سری‌های کاملاً خلاف‌جهت: Pearson نزدیک -۱.
- سری ثابت با واریانس صفر: خروجی unavailable/null، بدون crash.
- دادهٔ کمتر از حداقل نمونه: insufficient_data.
- timestamp نامتوازن و missing observations: فقط join هم‌زمان؛ بدون پرکردن صفر.
- کندل باز و available_at آینده: رد شود.
- duplicate timestamp و duplicate symbol: رفتار صریح و تست‌شده.
- outlier شدید: حساسیت Pearson ثبت شود و Spearman به‌عنوان خروجی جداگانه بررسی شود.
- تغییر پنجره: خروجی هر window مستقل و قابل بازتولید باشد.
- beta با benchmark ثابت و beta غیرقابل محاسبه در واریانس صفر.
- دادهٔ آینده، survivorship bias و تغییر universe تاریخی.
- اثبات اینکه lesson خروجی score ندارد و Radar را mutate نمی‌کند.
- تست جلوگیری از دوباره‌شماری عامل BTC بین درس‌ها.

## ۱۱. چک‌لیست وضعیت

- [x] سورس مورد انتظار برای تابع correlation بررسی شد؛ تابعی با نام/رفتار correlation یا cross-asset در فایل‌های بررسی‌شده یافت نشد.
- [x] نبود کلید درس ۱۱ در `run_context` بررسی شد.
- [x] مبانی Pearson، rolling correlation و beta مستند شد.
- [x] محدودیت‌های بازار رمزارز و ریسک look-ahead ثبت شد.
- [x] تست‌های موردنیاز برای پیاده‌سازی آینده تعریف شدند.
- [x] طراحی قرارداد داده و provenance برای بازده، زمان دسترسی و metadata بازار.
- [x] پیاده‌سازی تابع واقعی Pearson/beta و rolling windows.
- [x] اتصال در sidecar جداگانه `run_advanced` و مسیر اصلی `run_full_genesis_evidence`؛ نه داخل `run_context` درس‌های ۶ تا ۱۰.
- [x] نوشتن و اجرای تست‌های واحد، رگرسیون و آرشیو واقعی.
- [ ] گسترش اعتبارسنجی خارج از نمونه، cross-venue و کنترل multiple-comparison/data snooping.

## منابع پژوهشی

[۱] *Cryptocurrency Market Consolidation in 2020–2021*, Entropy (2021). دربارهٔ محدودیت‌های Pearson در سری‌های ناایستا و روش‌های detrended cross-correlation: https://www.mdpi.com/1099-4300/23/12/1674

[۲] *Volatility and returns connectedness in cryptocurrency markets: Insights from graph-based methods* (2023). توضیح تشکیل correlation matrix با Pearson و محدودیت حساسیت به outlier و روابط غیرخطی: https://doras.dcu.ie/29235/7/1-s2.0-S0378437123009044-main.pdf

[۳] *Modelling and forecasting risk dependence and portfolio VaR for cryptocurrencies* (2023). نمونه‌ای از correlation متحرک ۳۰ روزه برای بازده رمزارزها: https://link.springer.com/article/10.1007/s00181-023-02360-7

[۴] *A seesaw effect in the cryptocurrency market* (Journal of Empirical Finance, 2023). پژوهش دربارهٔ cross-predictability و ضرورت استفاده صرفاً از اطلاعات در دسترس زمان تصمیم: https://doi.org/10.1016/j.jempfin.2023.101428



## پیاده‌سازی اجرایی درس ۱۱ — ۲۹ نوامبر ۲۰۲۶

تابع اجرایی جدید در `backend/learning/storm_genesis_advanced.py`:

`analyze_market_correlation(asset_returns, benchmark_returns, observed_at_ms, asset_metadata, benchmark_metadata, windows, min_samples, max_age_ms)`

- ورودی بازده‌ها باید `timestamp_ms`، `available_at_ms` و `return_value` داشته باشد. timestampها در هر سری باید اکیداً صعودی و یکتا باشند.
- فقط timestampهای دقیقاً مشترک بین دارایی و benchmark join می‌شوند؛ missing با صفر پر نمی‌شود.
- timeframe، quote currency و return unit دو طرف باید یکسان باشد؛ metadata ناسازگار باعث `incompatible_market_metadata` می‌شود.
- freshness روی آخرین مشاهدهٔ مشترک کنترل می‌شود؛ تاریخچهٔ قدیمی‌تر در پنجرهٔ rolling حذف نمی‌شود، مشروط بر اینکه در زمان observed قابل دسترس بوده باشد.
- Pearson و beta روی کل نمونهٔ مشترک و پنجره‌های rolling مستقل محاسبه می‌شوند. پنجره‌ای که نمونهٔ کافی ندارد `insufficient_data` می‌گیرد.
- واریانس صفر خروجی null و `unavailable_zero_variance` می‌دهد؛ correlation صفر ساختگی تولید نمی‌شود.
- در خروجی صریحاً `causality_claimed=False` و `independence_claimed=False` باقی می‌ماند.

**محدودیت‌های فعلی:** Spearman، residual correlation پس از حذف عامل BTC، tail dependence، شبکهٔ چنددارایی و آزمون multiple-comparison در این نسخه پیاده نشده‌اند. این خروجی توصیفی است و رأی مستقل یا نمره تولید نمی‌کند.

تست‌های اجرایی در `tests/test_storm_genesis_advanced.py` اضافه شدند: همبستگی خطی و beta، join بدون imputation، نگهداری تاریخچهٔ ۹۰ مشاهده‌ای با freshness محدود، ناسازگاری metadata و zero variance.



### کنترل تکمیلی زمان دسترسی داده
در نسخهٔ فعلی، برای هر مشاهده شرط `available_at_ms >= timestamp_ms` نیز الزام شده است. اگر feed ادعا کند مقدار قبل از زمان رخداد/بسته‌شدن در دسترس بوده، ردیف invalid می‌شود. freshness همچنان روی آخرین مشاهدهٔ مشترک اعمال می‌شود تا پنجرهٔ تاریخی ۳۰/۹۰/۱۸۰تایی به‌خاطر قدیمی بودن ردیف‌های گذشته حذف نشود. تست رگرسیون این ناسازگاری زمانی در `test_correlation_rejects_observations_available_before_their_timestamp` ثبت شده است.


## ثبت نهایی درس ۱۱ — اتصال، آرشیو واقعی و نمره — ۳۰ نوامبر ۲۰۲۶

### معماری اتصال

درس ۱۱ عمداً داخل run_context درس‌های ۶ تا ۱۰ قرار نگرفته است. اتصال صحیح در sidecar مستقل درس‌های ۱۱ تا ۱۵ انجام می‌شود:
- run_advanced فراخوانی analyze_market_correlation را با asset_returns، benchmark_returns و correlation_metadata انجام می‌دهد.
- run_full_genesis_evidence خروجی را در lesson_11_to_15.lessons["11"] منتشر می‌کند.
- sidecar read-only است؛ خروجی correlation و beta رأی مستقل، causal claim یا score نمی‌سازد.
- تست full-runner این مسیر را با دادهٔ واقعی‌نما و assertهای ایمنی بررسی می‌کند.

### تست‌های افزوده‌شده

- correlation مثبت و beta مثبت.
- correlation منفی و beta منفی.
- timestampهای دقیق مشترک؛ missing timestamp بدون zero-fill.
- دادهٔ آینده حذف و status به partial تنزل می‌کند.
- timestamp تکراری یا خارج از ترتیب fail-closed می‌شود.
- آخرین مشاهدهٔ stale باعث null شدن correlation و beta می‌شود.
- availability پیش از timestamp رد می‌شود.
- حداقل نمونه، پنجره‌های rolling تکراری/نامعتبر، quote/timeframe و return-unit mismatch بررسی می‌شوند.
- اتصال lesson 11 به run_full_genesis_evidence و ثابت ماندن SHADOW_ONLY/read-only/Radar/no-orders بررسی می‌شود.

### آرشیو واقعی Binance Spot

هشت آرشیو ماهانهٔ checksum-verified برای BTCUSDT و ETHUSDT، interval روزانه، ماه‌های 2026-07 تا 2026-10 دریافت و replay شدند. از close روزانه، بازده simple close-to-close ساخته شد؛ برای هر return، available_at برابر بیشینهٔ زمان اصلاح/انتشار آرشیو ماه جاری و آرشیو close قبلی است. فقط timestampهای مشترک دقیق وارد محاسبه شدند.

| شاخص | نتیجه |
|---|---:|
| تعداد بازده‌های مشترک | 92 |
| دوره | 2026-08-01 تا 2026-10-31 |
| Pearson correlation | 0.886118 |
| Beta ETH نسبت به BTC | 1.229759 |
| Rolling 30 Pearson | 0.950131 |
| Rolling 60 Pearson | 0.929673 |
| Rolling 90 Pearson | 0.886188 |
| Missing joins | 0 |
| Status | available |

این خروجی فقط توصیف وابستگی تاریخی ETH به BTC در همین venue، quote و بازه است؛ نه رابطهٔ علّی و نه پیش‌بینی آینده.

### CI

- Genesis run 46443511548: **543 passed, 24 skipped**.
- ZIP Audit run 46443511586: success.
- Real Binance BTC/ETH correlation archive run 46443511423: **1 passed**.
- Foundation regression run 46442035722: **357 passed**؛ کد foundation در این مرحله تغییر نکرده است.

### نمرهٔ ثبت‌شده

**درس ۱۱: approved — ۹ از ۱۰.**

یک امتیاز به دلیل محدود بودن replay واقعی به دو دارایی، یک venue، یک timeframe و ۹۲ مشاهده کسر شد؛ Spearman، residual correlation، tail dependence، ماتریس چنددارایی و کنترل چندآزمونی در نسخهٔ فعلی نیستند. این محدودیت‌ها مستندند و مانع صحت محاسبهٔ Pearson/beta در دامنهٔ آزموده‌شده نیستند.

میانگین درس‌های تأییدشدهٔ ۳ تا ۱۱:

(10 + 9 + 9 + 10 + 9 + 9 + 9 + 9 + 9) / 9 = **9.22 / 10**

۹ درس approved و **۵۵ درس** بدون نمره و خارج از مخرج‌اند، نه صفر. Genesis همچنان SHADOW_ONLY/read-only و بدون سفارش واقعی باقی می‌ماند.

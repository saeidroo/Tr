# درس ۱۲ — رژیم بازار و هم‌زمانی روندها (Market Regime & Trend Synchronization)

> وضعیت فعلی: **تابع تجمیع‌کننده و تست‌های اجرایی پیاده‌سازی شده‌اند.**
> تابع: `synthesize_market_regime` در `backend/learning/storm_genesis_advanced.py`.
> اتصال: `run_advanced(payload)` ← `lessons["12"]`؛ با شواهد ورودی درس‌های ۵، ۶، ۱۰ و ۱۱.
> نقش: فقط هماهنگ‌سازی شواهد موجود، بدون رأی یا امتیاز مستقل؛ خروجی نهایی SHADOW_ONLY و UNKNOWN باقی می‌ماند.

## ۱. هدف

درس ۱۲ باید به این پرسش پاسخ دهد: آیا جهت و وضعیت بازار در BTC و مجموعهٔ آلت‌کوین‌ها هماهنگ است یا بازار چندپاره/ناهمسو است؟ همچنین باید روند را از نوسان جدا کند.

نمونه:
- BTC صعودی + breadth مثبت: شواهد هماهنگی صعودی؛
- BTC صعودی + breadth منفی: واگرایی/بازار چندپاره؛
- ساختار نزولی + volatility بالا: شرایط پرریسک نزولی؛
- ساختار mixed + volatility پایین: احتمال بازار خنثی/کم‌تحرک، نه سیگنال خرید.

هیچ‌یک از این برچسب‌ها به‌تنهایی پیش‌بینی یا توصیهٔ معامله نیست.

## ۲. سه محور مستقل

### الف) ساختار روند (درس ۵)

تابع واقعی `detect_swings` در `backend/learning/storm_genesis_foundation.py` سوئینگ‌های تأییدشده را تولید می‌کند. ساختار صعودی فقط وقتی ثبت می‌شود که دو swing high اخیر higher high و دو swing low اخیر higher low باشند؛ ساختار نزولی برعکس است. در غیر این صورت mixed/range یا insufficient structure.

نکتهٔ زمانی: pivot فقط پس از بسته‌شدن کندل سمت راست تأییدکننده منتشر می‌شود. استفاده از pivot قبل از `confirmed_at_ms` نگاه به آینده است.

### ب) رژیم نوسان (درس ۶)

تابع واقعی `analyze_volatility_regime` در `backend/learning/storm_genesis_context.py`:
- True Range را از high/low کندل جاری و close قبلی می‌سازد؛
- ATR را میانگین سادهٔ آخرین `atr_period` مقدار TR می‌گیرد؛
- `atr_pct = ATR / آخرین close`؛
- realized volatility را از انحراف معیار sample بازده‌های لگاریتمی اخیر می‌سازد؛
- با حدهای percentile 25 و 75 روی مقادیر تاریخی ATR%، regime را low/normal/high تعیین می‌کند؛
- اگر rolling history کمتر از ۱۰ نمونه باشد، `unknown` و `insufficient_history` می‌دهد.

این پیاده‌سازی ATR با Wilder smoothing نیست و regime آن صرفاً نوسانی است؛ جهت بازار را تعیین نمی‌کند.

### ج) پهنای بازار (درس ۱۰)

تابع واقعی `analyze_market_breadth`:
- فقط دارایی‌های `is_listed is True` و دادهٔ معتبر و در دسترس تا زمان مشاهده را می‌پذیرد؛
- جدیدترین timestamp مشترک موجود در ورودی را انتخاب می‌کند و snapshotهای قدیمی‌تر را کنار می‌گذارد؛
- تعداد advancers/decliners/unchanged، median return و relative breadth در برابر BTC را می‌دهد.

این تابع completeness کل universe تاریخی را تضمین نمی‌کند و نمادهای تکراری را deduplicate نمی‌کند. پس breadth فقط نسبت به universe ورودی قابل تفسیر است.

## ۳. ماتریس مفهومی رژیم

| ساختار/جهت | نوسان پایین | نوسان عادی | نوسان بالا |
|---|---|---|---|
| صعودی | صعود آرام؛ هنوز نیازمند breadth | صعود با حرکت متعارف | صعود پرنوسان؛ ریسک برگشت بالا |
| نزولی | نزول آرام/فرسایشی | نزول متعارف | فشار نزولی/تنش؛ بررسی کیفیت داده ضروری |
| mixed/range | بازار کم‌تحرک/رنج محتمل | بازار نامشخص یا انتقالی | آشفتگی/عدم قطعیت بالا |
| insufficient/unknown | نامشخص | نامشخص | نامشخص |

این جدول فقط راهنمای توصیف است. تا وقتی جهت breadth، پوشش universe و هم‌ترازی زمانی تأیید نشده، رژیم کل بازار نباید با یک ساختار تک‌دارایی تعیین شود.

## ۴. سنجش هماهنگی روندها

برای هر دارایی، جهت ساختار را از درس ۵ و رژیم نوسان را از درس ۶ با timestamp معتبر دریافت کن. برای universe همان snapshot point-in-time درس ۱۰ را به کار ببر.

یک طرح توصیفی قابل ممیزی می‌تواند این شاخص‌ها را گزارش کند:

\[
A_t=\frac{N_{up}-N_{down}}{N_{valid}}
\]

که در آن (N_{up}) و (N_{down}) تعداد دارایی‌های دارای ساختار صعودی و نزولیِ تأییدشده در یک universe معتبر و هم‌زمان هستند. دارایی‌های mixed و unknown باید جداگانه گزارش شوند و نباید از مخرج حذف پنهانی شوند.

همچنین:

\[
B_t=\frac{N_{advancers}-N_{decliners}}{N_{valid}}
\]

این شاخص با breadth درس ۱۰ مرتبط است، اما نباید به‌عنوان ویژگی مستقل دوم دوباره شمرده شود. (A_t) ساختار swing و (B_t) بازده snapshot را توصیف می‌کند؛ این دو مفهوم مرتبط اما یکسان نیستند.

**هشدار:** این فرمول‌ها مشخصات پیشنهادی‌اند، نه محاسبات موجود در کد. حداقل coverage، تعداد دارایی، وزن‌دهی universe و آستانه‌های برچسب‌گذاری هنوز باید با دادهٔ تاریخی و آزمون خارج از نمونه تعیین شوند.

## ۵. هم‌ترازی زمانی و point-in-time

- همهٔ اجزای تصمیم باید با `observed_at_ms` واحد ارزیابی شوند.
- فقط کندل‌های بسته‌شده و داده‌هایی که `available_at_ms <= observed_at_ms` دارند مجازند.
- pivot ساختاری تا زمان `confirmed_at_ms` قابل استفاده نیست.
- دادهٔ روزانهٔ باز، timezone نامشخص، timestamp تکراری یا snapshot ناهم‌زمان نباید به هماهنگی بازار تبدیل شود.
- اگر یکی از اجزای اصلی missing یا stale باشد، خروجی کل باید `partial` یا `unknown` شود؛ نه اینکه مقدار صفر جایگزین شود.
- universe باید point-in-time باشد تا دارایی‌های حذف‌شده از بازار از تاریخچه پاک نشوند.

## ۶. جلوگیری از دوباره‌شماری

این درس فقط یک لایهٔ تجمیع/تفسیر است:
- درس ۵ مالک شواهد swing structure است.
- درس ۶ مالک شواهد volatility regime است.
- درس ۱۰ مالک شواهد cross-sectional breadth است.
- درس ۱۱ (همبستگی) مالک شواهد وابستگی بین دارایی‌هاست و هنوز پیاده‌سازی نشده.

درس ۱۲ نباید همان ATR، swing یا breadth را دوباره به‌عنوان امتیاز مستقل اضافه کند. خروجی باید به evidence ID و منبع درس پایه ارجاع دهد. همبستگی بالا نیز به‌تنهایی تأیید بازار نیست؛ فقط میزان وابستگی را توضیح می‌دهد.

## ۷. آنچه در سورس فعلی واقعاً وجود دارد

ممیزی فایل‌های:
- `backend/learning/storm_genesis_foundation.py`
- `backend/learning/storm_genesis_context.py`
- `tests/test_storm_genesis_context.py`

یافته‌ها:
1. `detect_swings` ساختار swing را می‌سازد و `score=None` برمی‌گرداند.
2. `analyze_volatility_regime` فقط رژیم نوسان low/normal/high را توصیف می‌کند و `directional_implication="none"` دارد.
3. `analyze_market_breadth` آمار مقطعی universe را می‌سازد.
4. `run_context` فقط درس‌های ۶ تا ۱۰ را اجرا می‌کند؛ تجمیع درس ۱۲ در آن وجود ندارد.
5. هیچ تابعی برای market regime synchronization یا cross-asset trend alignment در فایل‌های ممیزی‌شده یافت نشد.
6. runner همچنان `score_1_to_10=None` و `verdict="NOT_EVALUATED"` دارد؛ `read_only=True` و `radar_mutation=False`.

## ۸. تست‌های موجود و تست‌های لازم

در `tests/test_storm_genesis_context.py` تست‌های مرتبط موجودند:
- درس ۶: `test_volatility_requires_sufficient_history`
- `test_volatility_is_descriptive_and_has_no_direction`
- `test_volatility_excludes_future_bars`
- `test_volatility_rejects_invalid_parameters`
- درس ۱۰: `test_breadth_requires_point_in_time_listed_universe`
- `test_breadth_excludes_future_availability`
- `test_breadth_does_not_mix_snapshot_timestamps`
- `test_breadth_returns_none_for_dominance_without_all_market_caps`
- runner: `test_context_runner_is_shadow_only_and_does_not_score`
- `test_context_runner_rejects_missing_observation_time`

تست‌های ساختار swing درس ۵ در فایل تست بنیادین باید جداگانه بازبینی شوند. **در این مرحله هیچ‌یک از تست‌ها اجرا نشده‌اند؛ فقط نام و محل تست‌های موجود شناسایی شده است.**

پیش از پذیرش پیاده‌سازی درس ۱۲، تست‌های جدید لازم:
1. همهٔ دارایی‌ها صعودی و breadth مثبت: alignment صعودی فقط با coverage کافی.
2. BTC صعودی ولی breadth منفی: واگرایی/fragmented، نه bullish confirmation.
3. ساختارهای صعودی و نزولی هم‌زمان: mixed/fragmented.
4. regime نوسان unknown: عدم صدور برچسب قطعی.
5. pivot پیش از زمان تأیید: رد یا حذف.
6. snapshotهای ناهم‌زمان: رد تجمیع.
7. future availability و کندل روزانهٔ باز: حذف.
8. coverage زیر حداقل: insufficient_data.
9. duplicate symbols و universe ناقص: رفتار صریح و قابل آزمون.
10. اثبات عدم دوباره‌شماری شواهد درس‌های ۵، ۶ و ۱۰.
11. runner همچنان shadow-only، read-only و بدون score/verdict قطعی باقی بماند.
12. عدم تغییر هرگونه فیلد، ترتیب یا رتبهٔ Radar.

## ۹. منابع پژوهشی

- Agakishiev et al. (2025), *Regime switching forecasting for cryptocurrencies*, Digital Finance. يشرح حالات low-volatility/high-volatility/distress ويستخدم buffer zones لتقليل تبديل الحالات المتكرر. https://link.springer.com/article/10.1007/s42521-024-00123-2
- Figà-Talamanca, Focardi & Patacca (2021), *Regime switches and commonalities of the cryptocurrencies asset class*, North American Journal of Economics and Finance. يدرس التحولات الفردية والمشتركة باستخدام Hidden Markov Models. https://doi.org/10.1016/j.najef.2021.101425
- Li (2024), *The risks of trading on cryptocurrencies: A regime-switching approach based on volatility jumps and co-jumping behaviours*, Applied Economics. يناقش تغير الارتباطات حسب نظام التقلب وسلوك القفزات المشتركة. https://doi.org/10.1080/00036846.2023.2170970
- Cortese, Kolm & Lindström (2023), *What drives cryptocurrency returns? A sparse statistical jump model approach*, Digital Finance. يقارن حالات bull/neutral/bear ويبرز أهمية الاتجاه والنشاط السوقي. https://doi.org/10.1007/s42521-023-00085-x

## ۱۰. چک‌لیست پذیرش

- [x] سورس واقعی درس‌های ۵، ۶ و ۱۰ بازبینی شد.
- [x] رفتار واقعی ATR، ساختار swing، breadth و runner ثبت شد.
- [x] تست‌های موجود شناسایی شدند؛ اجرای آن‌ها ادعا نمی‌شود.
- [x] مشخص شد تابع تجمیع رژیم/هماهنگی هنوز وجود ندارد.
- [x] قواعد جلوگیری از دوباره‌شماری و نگاه به آینده ثبت شد.
- [ ] تعریف قرارداد داده و حداقل coverage.
- [ ] پیاده‌سازی تابع تجمیع مستقل.
- [ ] افزودن تست‌های درس ۱۲.
- [ ] اتصال sidecar به runner بدون تغییر Radar.
- [ ] آزمون خارج از نمونه، پایداری رژیم و کنترل تغییر رژیم.



## پیاده‌سازی اجرایی درس ۱۲ — ۲۹ نوامبر ۲۰۲۶

تابع جدید `synthesize_market_regime` در `backend/learning/storm_genesis_advanced.py` پیاده‌سازی شد. این تابع موتور ویژگی مستقل نیست؛ هماهنگ‌کنندهٔ شواهد زیر است:

- ساختار روند تأییدشده از درس ۵؛
- رژیم نوسان از درس ۶؛
- breadth از درس ۱۰؛
- وضعیت وابستگی/همبستگی از درس ۱۱، صرفاً به‌عنوان context.

همهٔ زمان‌های ساختار، نوسان و snapshot پهنای بازار باید معتبر، تازه و <= observed_at_ms باشند. ساختار درس ۵ باید `lookahead_safe=True` داشته باشد و breadth برای رأی جهت‌دار باید universe کامل داشته باشد. breadth ناقص یا نوسان/ساختار ناموجود به `unknown` یا `partial` منجر می‌شود.

برچسب‌های توصیفی ممکن: `aligned_bullish`، `aligned_bearish`، `divergent`، `fragmented` و `unknown`. correlation به‌تنهایی هیچ رأی مثبت یا منفی نمی‌دهد.

**قانون جلوگیری از دوباره‌شماری:** خروجی درس ۱۲ به lessonهای منبع و مالکیت هر نوع شاهد ارجاع می‌دهد؛ ATR دوباره به‌عنوان امتیاز مستقل، swing دوباره به‌عنوان رأی جداگانه یا breadth دوباره به‌عنوان تأیید دوم جمع نمی‌شود. فیلد `is_aggregation_not_independent_signal=True` این قرارداد را آشکار می‌کند.

تست‌ها حالت هماهنگی صعودی، واگرایی ساختار و breadth و breadth ناقص را بررسی می‌کنند. این درس هنوز Hidden Markov Model، regime persistence یا آستانهٔ آماری کالیبره‌شده ندارد.

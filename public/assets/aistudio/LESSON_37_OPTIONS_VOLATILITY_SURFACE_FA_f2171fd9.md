# درس ۳۷ — سطح نوسان ضمنی اختیار معامله

## هدف
اندازه‌گیری skew و ساختار زمانی نوسان ضمنی اختیارها، با استفاده از جفت‌های هم‌منبع Call/Put نزدیک دلتا ۲۵. خروجی فقط توصیف بازار مشتقه و context ریسک است؛ نه پیش‌بینی قیمت، رأی LONG/SHORT یا احتمال سود.

## قرارداد ورودی
تابع: `analyze_options_volatility_surface(observations, observed_at_ms, policy)`

هر ردیف باید شامل موارد زیر باشد:
- `source_id`، `instrument_id` و شناسه یکتای قرارداد `contract_id`
- `option_type`: فقط `call|put`
- `snapshot_time_ms` و `available_at_ms`
- `expiry_time_ms`
- `delta`: دلتا علامت‌دار؛ Call مثبت و Put منفی
- `implied_vol_pct` همراه با `implied_vol_unit="percent"`
- `evidence_id` اختیاری؛ اگر ارسال شود باید معتبر و یکتا باشد.

واحد IV در ورودی صریح است؛ داده‌ای که واحد آن مفقود یا `decimal` باشد رد می‌شود. `max_implied_vol_pct` به‌صورت پیش‌فرض ۱۰۰۰ درصد است و از مقادیر نامعقول/overflow محافظت می‌کند. Policy همچنین شامل instrument، زمان دسترسی، `max_age_ms`، حداقل source و tenor، حداکثر skew و inversion، `max_25d_delta_distance` (پیش‌فرض 0.05) و `max_snapshot_skew_ms` است.

## الگوریتم و کنترل کیفیت
1. instrument، نوع اختیار، علامت دلتا، زمان‌ها، سررسید آینده، واحد و بازه IV اعتبارسنجی می‌شوند.
2. شناسهٔ قرارداد با کلید `(source_id, contract_id)` یکتا است؛ چند strike در یک source و سررسید مجاز است، اما قرارداد تکراری رد می‌شود.
3. در هر سررسید، جفت Call/Put فقط از همان source انتخاب می‌شود. جفت‌کردن Call یک صرافی با Put صرافی دیگر ممنوع است.
4. برای هر source، نزدیک‌ترین Call و Put به `|delta|=0.25` انتخاب می‌شود. هر دو باید از حد `max_25d_delta_distance` عبور کنند.
5. snapshot دو سمت یک جفت باید در محدودهٔ `max_snapshot_skew_ms` باشد؛ جفت خارج از محدوده حذف و علت آن در `excluded_source_pairs` ثبت می‌شود.
6. هر tenor باید حداقل `min_sources` جفت هم‌منبع معتبر داشته باشد. IV و skew هر tenor از جفت‌های آن tenor با میانه تجمیع می‌شوند.
7. تازگی فقط با قدیمی‌ترین snapshot جفت‌های مشارکت‌کننده سنجیده می‌شود؛ ردیف orphan در شمارش source و freshness مؤثر نیست.
8. evidence ID صریح malformed یا تکراری رد می‌شود. ID مشتق‌شده از source، قرارداد و timestamp فقط هویت محلی می‌دهد و اصالت یا استقلال منبع را اثبات نمی‌کند.

## معنای خروجی
- `median_put_call_skew_pct`: میانهٔ skew سررسیدهای معتبر؛ skew هر source برابر IV Put منهای IV Call است.
- `front_back_call_iv_inversion_pct`: IV کوتاه‌ترین سررسید منهای IV بلندترین سررسید؛ مقدار مثبت یعنی IV کوتاه‌مدت بالاتر است.
- عبور از آستانه فقط در `options_state=surface_stress` ثبت می‌شود.
- خروجی همواره `stance=neutral`، `risk_context_only=true` و `directional_vote=false` است و Lesson 37 از حوزه‌های رأی‌دهندهٔ Lesson 40 حذف شده است.
- `source_independence=not_verified`: چند source لزوماً مستقل یا دارای مالکیت متفاوت نیستند.

## امکان بازپخش تاریخی
منبع دادهٔ مناسب برای آزمایش انتخاب شد: Tardis گزینه‌های Deribit و OKX را در قالب `options_chain` عرضه می‌کند. مستندات آن برای هر ردیف symbol، exchange، timestamp و local_timestamp به میکروثانیه UTC، نوع اختیار، strike، expiry، bid/ask/mark IV، underlying price و delta را شرح می‌دهد. دادهٔ options_chain برای روز اول ماه نمونهٔ قابل دریافت بدون API key دارد؛ نمونهٔ مستند Deribit و OKX هر دو برای 2020-03-01 معرفی شده‌اند.

- [مستندات options_chain و schema](https://docs.tardis.dev/downloadable-csv-files/data-types.md#options_chain)
- [جزئیات پوشش تاریخی Deribit](https://docs.tardis.dev/historical-data-details/deribit.md)
- [راهنمای دانلود CSV تاریخی](https://docs.tardis.dev/downloadable-csv-files/overview.md)

روش بازپخش پیشنهادی: دریافت checksum/اندازه و نگهداری raw CSV؛ تبدیل microsecond به millisecond؛ ساخت snapshot as-of با آخرین رکورد هر قرارداد تا زمان هدف؛ انتخاب IV basis ثابت (ترجیحاً mark_iv، یا bid/ask IV فقط با قاعدهٔ از پیش ثبت‌شده)؛ حفظ timestamp و source؛ سپس ساخت قراردادهای ورودی این درس. چون فایل خام در این اجرا دریافت و checksum آن ثبت نشده، **هنوز replay تاریخی اجرا نشده است** و هیچ عدد ساختگی وارد نتایج نمی‌شود. نمونهٔ tradeهای تاریخی به‌تنهایی جایگزین surface هم‌زمان نیست.

## تست و وضعیت
- تست‌ها شامل paired surface چندمنبعی و چندسررسید، انتخاب نزدیک‌ترین 25-delta، رد واحد IV نامشخص/اعشاری، contract/evidence ID تکراری، freshness و جفت ناهم‌زمان، Runner و عدم رأی جهت‌دار هستند.
- CI تأییدشده برای کد و تست‌های Lessons 37–38 روی commit `d006972269088df383948255c62ce2cc6615853e`: **639 passed, 24 skipped**؛ ZIP Audit نیز موفق.
- درس ۳۷ از نظر کد و تست نرم‌افزاری سخت‌سازی شده؛ بازپخش تاریخی و ارزیابی خارج از نمونه باز است. نمرهٔ رسمی و ادعای پیش‌بینی/سودآوری ثبت نشده است.
- `SHADOW_ONLY`، `score=null`، `genesis_score=null`، `verdict=UNKNOWN` و سفارش واقعی غیرفعال باقی می‌مانند.

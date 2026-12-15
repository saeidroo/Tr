# درس ۱۲ — رژیم بازار و هم‌زمانی روندها

## هدف
ترکیب شواهد موجود برای توصیف هماهنگی یا واگرایی ساختار روند و پهنای بازار، با استفاده از رژیم نوسان به‌عنوان زمینهٔ ریسک. این درس یک تحلیل‌گر تجمیعی است؛ دادهٔ منبع را بازتولید نمی‌کند و رأی مستقل نمی‌سازد.

## مالکیت شواهد
- درس ۵ مالک ساختار روند و swingهای تأییدشده است.
- درس ۶ مالک رژیم نوسان است؛ نوسان بالا/پایین جهت بازار را تعیین نمی‌کند.
- درس ۱۰ مالک پهنای بازار و کامل بودن universe نقطه‌درزمان است.
- درس ۱۱ مالک وابستگی/همبستگی است؛ فقط زمینهٔ خوشه‌بندی ریسک است و رأی جهت‌دار ندارد.

## قرارداد ورودی
تابع `synthesize_market_regime` سه خروجی ساختاریافتهٔ درس‌های ۵، ۶ و ۱۰ را دریافت می‌کند:
- ساختار: `status=available`، `lookahead_safe=true`، `interval_integrity=true`، `structure` از مجموعهٔ uptrend_structure/downtrend_structure/mixed_or_range و `observation_time_ms`.
- نوسان: `status=available`، `regime` از low/normal/high و `quality` با `observed_at_ms`، `timestamps_strictly_increasing=true` و `interval_spacing_verified=true`.
- پهنا: `status=available`، `universe_complete=true`، `universe_is_point_in_time=true`، `universe_timestamp_ms` و شمارش غیرمنفی صحیح `asset_count/advancers/decliners/unchanged` که مجموع سه دسته باید دقیقاً برابر asset_count باشد و asset_count حداقل ۲ باشد.
- زمان مشاهده و همهٔ زمان‌های مؤثر باید مثبت، حداکثر تا observed و در بازهٔ freshness تنظیم‌شده باشند. در صورت وجود `available_at_ms`، این زمان نباید پیش از timestamp رخداد باشد یا بعد از زمان مشاهده قرار گیرد.

## منطق طبقه‌بندی
- ساختار صعودی + پهنای مثبت: `aligned_bullish`.
- ساختار نزولی + پهنای منفی: `aligned_bearish`.
- ساختار صعودی/نزولی در برابر پهنای مخالف یا متوازن: `divergent`.
- ساختار خنثی/رنج همراه با پهنای مثبت یا منفی: `fragmented`.
- شواهد ناقص، نامعتبر یا ناکافی، یا ترکیب غیرقابل طبقه‌بندی: `unknown`.
رژیم نوسان در coverage و زمینهٔ ریسک لحاظ می‌شود، اما طبقه‌بندی جهت را تغییر نمی‌دهد. همبستگی درس ۱۱ نیز فقط context است.

## خروجی و ایمنی
خروجی شامل status، market_regime، وضعیت و دلیل هر جزء، زمان شواهد، میزان پوشش، مالکیت درس‌های منبع و reason codeها است. `score` همیشه null و `directional_vote=false` است. سیاست دوباره‌شماری صریحاً `references_only_no_second_score_contribution` است.
درس ۱۲ حق تغییر عضویت/ترتیب/رتبهٔ Radar یا ارسال سفارش ندارد. در آینده مسیر تحلیل دستی و Radar باید همین قرارداد و همین تابع مشترک را فراخوانی کنند؛ این سند به‌تنهایی ادعای اتصال عملیاتی UI تحلیل دستی نیست.

## تست‌ها
1. حالت‌های aligned bullish و bearish، divergent، fragmented و unknown.
2. timestamp کهنه/آینده/نامعتبر و availability ناسازگار.
3. structure بدون look-ahead safety یا interval integrity.
4. volatility بدون ترتیب زمانی یا interval معتبر.
5. universe ناقص، شمارش منفی/بولی/اعشاری و جمع ناسازگار با asset_count.
6. اثبات اینکه تغییر volatility یا correlation جهت alignment را تغییر نمی‌دهد.
7. اتصال در run_advanced و full Genesis sidecar با SHADOW_ONLY/read-only و بدون اثر بر Radar یا سفارش‌ها.
8. replay تاریخی با آرشیوهای checksum-verified روزانهٔ BTCUSDT و ETHUSDT سال ۲۰۲۳، روی prefixهای point-in-time؛ این آزمون کارایی معاملاتی یا جامعیت کل بازار را اثبات نمی‌کند.

## محدودیت‌ها
- breadth تاریخیِ آزموده‌شده در این درس universe دو دارایی BTC/ETH است و نمایندهٔ کل بازار نیست.
- HMM، regime persistence بین چند snapshot و مدل احتمالاتی پیاده‌سازی نشده‌اند.
- نتیجه پیش‌بینی قیمت، احتمال سود، توصیهٔ خرید/فروش یا نمرهٔ نامزد نیست.
- تا پایان پروژه فقط آرشیو تاریخی/fixture مجاز است؛ دادهٔ زنده اجرا یا متصل نمی‌شود.

## معیار پذیرش
تمام قراردادها، آزمون‌های منفی/مرزی، full-runner و replay تاریخی باید در CI موفق باشند؛ هیچ باگ شناخته‌شده یا blocker باز باقی نماند. نمرهٔ آموزشی این درس فقط کیفیت تکمیل و ممیزی پیاده‌سازی را می‌سنجد، نه عملکرد معاملاتی.

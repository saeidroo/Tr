# درس ۱۳ — فشار نقدشوندگی و جریان سرمایه

## هدف
تفکیک دو نوع شاهد که نباید با هم اشتباه شوند:
1. فشار در عمق/اسپرد بازار که از snapshotهای دفتر سفارش یا آرشیو عمق بازار می‌آید.
2. جریان انتقال سرمایه که از providerهای برچسب‌گذار آدرس/کیف‌پول/صرافی می‌آید.
جریان انتقال، order flow نیست و به‌تنهایی اثبات خرید، فروش یا ورود سرمایه به بازار نیست.

## ورودی و مالکیت داده
### snapshotهای BBO/L2
تابع `analyze_liquidity_stress_and_capital_flow` snapshotهای دارای timestamp و available_at، instrument، quote currency، تعداد depth levels، spread_bps و bid/ask quote depth دریافت می‌کند. عمق bid و ask فقط در واحد quote یکسان با هم مقایسه می‌شوند. spread و depth baseline فقط از snapshotهای پیشین ساخته می‌شود؛ snapshot جاری در baseline خودش وارد نمی‌شود.

### آرشیو Binance USD-M bookDepth
تابع `analyze_binance_bookdepth_depth_stress` آرشیو CSV تاریخی `timestamp,percentage,depth,notional` را می‌خواند. برای باند انتخاب‌شده (در آزمون فعلی ±۱٪)، notional باند bid و ask را در هر timestamp جفت می‌کند و مجموع عمق quote را با median نمونه‌های قبلی مقایسه می‌کند. این داده، depth در باند درصدی قیمت است و raw per-level L2 یا best bid/ask نیست. بنابراین:
- فقط فشار عمق قابل سنجش است.
- spread_bps از این فایل ساخته یا حدس زده نمی‌شود.
- `spread_status=not_present_in_binance_bookdepth_archive` و `combined_spread_depth_stress=unknown` می‌ماند.
- شناسهٔ منبع، checksum فایل و زمان انتشار/دسترسی آرشیو در خروجی حفظ می‌شوند.

### جریان سرمایه
رویدادهای flow شامل timestamp، available_at، instrument، جهت inflow/outflow، amount، unit، source و event_id هستند. freshness جریان از freshness snapshot دفتر سفارش مستقل است و پنجرهٔ رویداد و حداکثر سن رویداد جداگانه کنترل می‌شوند. جمع‌ها فقط برای source و unit یکسان محاسبه می‌شوند. شناسهٔ رویداد در scope منبع deduplicate می‌شود؛ event_id تکراری در دو provider مختلف، دو رویداد مستقل محسوب می‌شود. duplicate دقیق و خارج بودن از پنجره گزارش می‌شوند ولی به‌تنهایی دادهٔ معتبر پنجرهٔ جاری را خراب نمی‌کنند؛ conflict، شناسهٔ مفقود یا دادهٔ خراب وضعیت را partial می‌کند.

## الگوریتم فشار نقدشوندگی
- spread ratio = spread جاری / median spread از snapshotهای قبلی.
- depth ratio = مجموع bid/ask quote depth جاری / median مجموع عمق از snapshotهای قبلی.
- شروط `spread_ratio_min` و `depth_ratio_max` فقط policy تنظیم‌شده توسط caller هستند؛ threshold جهانی یا توصیه معامله نیستند.
- baseline به تعداد نمونهٔ حداقلی نیاز دارد.
- gap زمانی بزرگ‌تر از `max_snapshot_gap_ms` یک sequence جدید می‌سازد؛ baseline و persistence از sequence قبلی به sequence جدید پل نمی‌زنند.
- دادهٔ آینده، کهنه، شناسه/واحد ناسازگار، timestamp نامرتب یا available_at قبل از timestamp رد می‌شود.

## خروجی و ایمنی
- خروجی‌ها توصیفی و با `score=null` هستند.
- BookDepth فقط عمق باندی را گزارش می‌کند؛ نه spread و نه کل بازار را.
- سرمایهٔ منتقل‌شده سیگنال خرید/فروش نیست و authenticity provider به‌صورت خودکار اثبات نمی‌شود.
- درس ۱۳ رأی مستقل یا نمرهٔ معاملاتی اضافه نمی‌کند.
- SHADOW_ONLY/read-only حفظ می‌شود؛ سفارش واقعی و تغییر عضویت/رتبه/ترتیب Radar خاموش است.
- هیچ stream، polling یا درگاه زنده‌ای ساخته یا فعال نمی‌شود.

## آزمون‌ها و شواهد
- تست‌های واحد: flow max-age مستقل، event-id با scope provider، duplicate/conflicting duplicate، داده خارج از پنجره، availability نامرتب، numeric overflow، baseline حداقلی و reset در gap.
- تست runner: اتصال lesson 13 به `run_advanced` و حفظ read-only/no-order/no-Radar-mutation.
- تست آرشیو: Binance USD-M BTCUSDT bookDepth روز 2024-03-01، دانلود ZIP و CHECKSUM در CI، اعتبارسنجی SHA-256، دو باند ±۱٪ و replay بعد از زمان Last-Modified آرشیو.
- آرشیو bookDepth spread ندارد؛ برای همین آزمون تاریخی spread را نمی‌سازد و بخش combined را unknown نگه می‌دارد.
- آرشیوهای تاریخی bookTicker در USD-M از 2024-04-01 به بعد متوقف شده‌اند؛ دریافت‌کننده باید missing spread را unavailable بداند، نه اینکه از کندل یا باند depth تخمین بزند.

## محدودیت‌های باقی‌مانده
- replay واقعی فعلی BTCUSDT، یک روز، یک venue، USD-M futures و باند ±۱٪ است؛ این پوشش معادل universe کامل یا چندرژیمی نیست.
- برای آزمون spread واقعی و چند سطح raw L2 به آرشیو مستقل با provenance، snapshot/delta sequencing و checksum نیاز است.
- جریان انتقال سرمایه در این مرحله با fixtureهای کنترل‌شده تست می‌شود؛ آرشیو تاریخی مستقل و اصالت‌سنجی‌شده برای transfer flows هنوز به پروژه متصل نیست.
- VWAP، slippage و market impact هنوز پیاده‌سازی نشده‌اند.
- این درس احتمال سود، جهت قیمت یا مجوز معامله تولید نمی‌کند.

## معیار پذیرش
CI باید تست‌های unit، full-runner و replay آرشیو checksum-verified را موفق کند. تا وقتی spread خام و transfer-flow تاریخی مستقل فراهم نشده، این محدودیت‌ها باید در خروجی unknown/unverified بمانند و امتیاز درس فقط کیفیت تکمیل محدودهٔ پیاده‌شده را اندازه بگیرد.


## ممیزی و نمرهٔ نهایی

- تست Genesis: run `46459928339`، **566 passed / 24 skipped**.
- تست Foundation و replay آرشیو واقعی BookDepth: run `46459928287`، **360 passed**؛ فایل روزانهٔ BTCUSDT با CHECKSUM تأیید شد.
- ZIP Audit روی main پس از merge: run `46460178035` موفق.
- نمرهٔ تأییدشدهٔ درس ۱۳: **۹ از ۱۰**. یک امتیاز بابت محدودیت آرشیو به باند عمق درصدی (بدون spread واقعی/raw L2) و نبود آرشیو تاریخی مستقل transfer-flow کسر شده است.
- این نمره، کیفیت پیاده‌سازی و آزمون است؛ نه نمرهٔ بازار یا احتمال سود.

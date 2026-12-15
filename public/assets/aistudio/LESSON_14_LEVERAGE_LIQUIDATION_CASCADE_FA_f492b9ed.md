# درس ۱۴ — اهرم، لیکوییدیشن و آبشار کاهش اجباری موقعیت‌ها

**نام فنی:** Leverage, Liquidation & Deleveraging Cascade  
**تابع:** `analyze_leverage_liquidation_cascade` در `backend/learning/storm_genesis_advanced.py`  
**اتصال:** `run_advanced(payload) → lessons["14"]`  
**حالت:** SHADOW_ONLY / read-only؛ بدون سفارش و بدون تغییر Radar.

## ۱. هدف و مرز استنباط

این درس بررسی می‌کند آیا سه شاهد مستقل در یک بازهٔ زمانی و برای یک قرارداد با هم سازگارند یا خیر:

1. جهش ارزش اسمی رویدادهای لیکوییدیشن نسبت به پنجره‌های قبلی؛
2. کاهش Open Interest در همان ابزار و با واحد ثابت؛
3. بدترشدن نقدشوندگی، یعنی افزایش spread و کاهش depth.

خروجی فقط یک فرضیهٔ قاعده‌محور است. حتی اجتماع این سه شرط، علت سقوط، آبشار کامل بازار، جهت آیندهٔ قیمت یا احتمال سود را اثبات نمی‌کند. کد همیشه `causality_proven=False` و `score=None` برمی‌گرداند.

## ۲. مفاهیم و محاسبات

### ۲.۱ ارزش اسمی لیکوییدیشن

برای یک قرارداد خطی با قرارداد/واحد مشخص:

`Notional = |Quantity| × ExecutionPrice × ContractMultiplier`

در آرشیو تاریخی مورد آزمایش، provider فیلدهای quantity و average_price/price را عرضه می‌کند؛ مقدار notional از حاصل‌ضرب مقدار اجراشده در قیمت میانگین اجرا ساخته می‌شود. این تبدیل فقط برای همان قرارداد و quote مشخص معتبر است. قراردادهای inverse یا چندارزی بدون فرمول و multiplier مستند نباید با همین قاعده جمع شوند.

ارزش لیکوییدیشن پنجرهٔ جاری:

`L_current = Σ notional_i` برای `observed_at - window < event_time_i ≤ observed_at`

پنجره‌های baseline کامل و قبلی جداگانه جمع می‌شوند. رویدادهای تکراری با fingerprint یکسان دوباره‌شماری نمی‌شوند؛ اگر یک `event_id` با اطلاعات متفاوت (از جمله available time) تکرار شود، همهٔ نسخه‌های آن ID از محاسبه کنار گذاشته و کامل‌بودن feed رد می‌شود.

### ۲.۲ جهش مقاوم (Robust Z)

`RobustZ = (L_current − Median(L_baseline)) / (1.4826 × MAD(L_baseline))`

MAD برابر median انحراف مطلق از median است. اگر MAD صفر یا baseline ناکافی باشد، burst قابل محاسبه نیست و درس از رأی‌دادن خودداری می‌کند. آستانهٔ `liquidation_robust_z_min` تنظیم caller است و قانون عمومی همهٔ صرافی‌ها نیست.

### ۲.۳ تغییر Open Interest

`OI_change_pct = 100 × (OI_last − OI_first) / OI_first`

فقط نمونه‌های هم‌ابزار، هم‌واحد، مرتب و داخل lookback معتبر هستند. `available_at_ms` قبل از `timestamp_ms`، زمان آینده، واحد متغیر، شناسهٔ ابزار متفاوت یا دادهٔ کهنه رد می‌شود. افت OI به‌تنهایی نشانگر لیکوییدیشن نیست؛ بستن داوطلبانهٔ موقعیت، انتقال قرارداد، سررسید و تغییر روش ارزش‌گذاری نیز ممکن است OI را کاهش دهد.

### ۲.۴ فشار نقدشوندگی

`spread_ratio = current_spread_bps / median(previous_spread_bps)`

`depth_ratio = current_depth_quote / median(previous_depth_quote)`

نمونهٔ جاری هرگز وارد baseline نمی‌شود. دست‌کم سه snapshot قبلی لازم است؛ همچنین حداقل span زمانی و حداکثر فاصلهٔ مجاز snapshotها کنترل می‌شود. timestampها باید صعودی و available timeها غیرکاهشی باشند. آخرین snapshot باید تازه باشد؛ نمونه‌های قدیمی‌تر baseline فقط به دلیل قدیمی بودن حذف نمی‌شوند، اما باید در پنجرهٔ مجاز، با ترتیب و provenance زمانی معتبر باقی بمانند.

فشار نقدشوندگی فقط زمانی برقرار است که هم‌زمان:
- `spread_ratio >= spread_ratio_min`
- `depth_ratio <= depth_ratio_max`

### ۲.۵ فرضیهٔ نهایی

فقط در صورت معتبر بودن هر سه مؤلفه:
- `liquidation_burst = true)
- `open_interest_decline = true)
- `liquidity_stress = true)

فرضیه `rule_supported_cascade_hypothesis` می‌شود. اگر هر مؤلفه موجود، کامل یا قابل اتکا نباشد، خروجی `partial / unknown` می‌ماند. اگر هر سه قابل محاسبه باشند اما شرط‌ها برقرار نباشند، نتیجه `not_supported_by_configured_rule` است؛ این هم اثبات نبود آبشار نیست.

## ۳. قرارداد ورودی و زمان‌ها

همهٔ زمان‌های داخلی بر حسب میلی‌ثانیهٔ UTC هستند:

| ورودی | فیلدهای کلیدی | قاعده |
|---|---|---|
| Liquidation events | event_id, timestamp_ms, available_at_ms, instrument_id, notional, unit, side, source | ID، source، ابزار و quote معتبر و یکسان؛ notional مثبت |
| Feed quality | is_complete, coverage_start_ms, available_at_ms, source, is_sampled, covers_all_market_liquidations | metadata پوشش و زمان دسترسی؛ sampled بودن جدا از complete بودن ثبت می‌شود |
| Open Interest | timestamp_ms, available_at_ms, instrument_id, value, unit | سری مرتب، همان قرارداد و واحد ثابت |
| Liquidity snapshots | timestamp_ms, available_at_ms, instrument_id, quote_currency, spread_bps, depth_quote | spread/depth مثبت، ابزار و quote یکسان، ترتیب/فاصله معتبر |
| Policy | liquidation_robust_z_min, spread_ratio_min, depth_ratio_max | پارامترهای قابل تنظیم و غیرجهانی |

زمان رخداد (`timestamp_ms`) با زمان دسترسی (`available_at_ms`) یکی نیست. هیچ رکوردی نباید پیش از زمان واقعیِ دسترسی برای تصمیم تاریخی استفاده شود. رکورد آینده، دادهٔ خارج از lookback، و duplicate متعارض اجازهٔ تأیید نمی‌دهد.

برای مقدار `event_feed_quality` فیلد `is_complete=True` به‌تنهایی کافی نیست. علاوه بر پوشش زمانی و زمان دسترسی، منبع باید صریحاً `covers_all_market_liquidations=True` و `is_sampled=False` داشته باشد. اگر آرشیو به‌طور کامل دانلود شده اما فید صرافی نمونه‌برداری‌شده باشد، `archive_capture_complete=True` ممکن است برقرار باشد، ولی `market_census_complete=False` و `feed_capture_complete=False` می‌ماند؛ بنابراین burst رأی نمی‌گیرد.

## ۴. ممیزی دادهٔ تاریخی چندمنبعی

برای replay تاریخی یک ساعت ثابت از Binance USD-M Futures، یعنی ۵ اکتبر ۲۰۲۶ ساعت ۱۹:۰۰ UTC، از آرشیو عمومی CryptoHFTData استفاده می‌شود. این نمونه پس از ارائهٔ checkpointهای ساعتی L2 انتخاب شده تا بازسازی کتاب سفارش از snapshot واقعی شروع شود. سه نوع دادهٔ مورد استفاده:

- **Liquidations:** فیلدهای زمان رویداد، زمان دریافت، symbol، side، quantity و average/last price؛ رویدادها فقط به BTCUSDT محدود می‌شوند.
- **Open Interest:** snapshotهای تاریخی پنج‌دقیقه‌ای؛ timestamp صرافی و receive time جداگانه نگه داشته می‌شوند.
- **Order book:** پیام‌های L2 شامل snapshot/update، event/receive time و sequence IDها؛ کتاب از snapshot ساخته و updateها فقط با پیوستگی sequence اعمال می‌شوند.

منابع فنی:
- [CryptoHFTData — Liquidation Data](https://www.cryptohftdata.com/datasets/crypto-liquidation-data)
- [CryptoHFTData — Open Interest Data](https://www.cryptohftdata.com/datasets/crypto-open-interest-data)
- [CryptoHFTData — Order Book Data](https://www.cryptohftdata.com/datasets/crypto-orderbook-data)

### محدودیت حیاتی liquidation feed

فید عمومی Binance ارسالی از مسیر force-order ممکن است در هر ثانیه حداکثر یک snapshot برای هر نماد ارائه کند؛ بنابراین رکوردهای آرشیو، census کامل تمام liquidationهای بازار نیستند و باید به‌عنوان نمونه/حد پایین مشاهده‌شده تفسیر شوند. به همین دلیل replay تاریخی عمداً `is_complete=False`، `is_sampled=True` و `covers_all_market_liquidations=False` قرار می‌دهد. در نتیجه حتی با وجود دادهٔ واقعی OI و دفتر سفارش، خروجی باید `partial` و بدون رأی بماند. این انتخاب محافظه‌کارانه است، نه شکست تست.

### بازسازی L2

- هر snapshot کتاب را از نو می‌سازد.
- update فقط وقتی اعمال می‌شود که previous-final ID با آخرین update ID ثبت‌شده مطابق باشد و محدودهٔ sequence، update بعدی را پوشش دهد.
- پس از گسست sequence، کتاب نامعتبر می‌شود تا snapshot بعدی؛ عمق/اسپرد از کتاب ناقص ساخته نمی‌شود.
- spread از بهترین bid/ask واقعی بازسازی‌شده محاسبه می‌شود؛ depth quote جمع ارزش bid و ask در فاصلهٔ ±۱٪ از mid است. این مقدار proxy مشخص همین تست است، نه تعریف جهان‌شمول عمق.

SHA-256 آرشیوها در هر اجرای CI پس از دانلود محاسبه و در GitHub Actions Step Summary ثبت می‌شود. این digestها محلی هستند؛ چون provider برای این فایل‌ها checksum امضاشدهٔ مستقل ارائه نکرده، نباید آن‌ها را امضای ناشر یا اثبات اصالت مستقل تلقی کرد.

## ۵. اتصال در Genesis

درس ۱۴ در sidecar درس‌های ۱۱ تا ۱۵ داخل `run_advanced` اجرا می‌شود. تنظیم‌ها از payload عبور می‌کنند:
- `cascade_min_liquidity_baseline_samples`
- `cascade_min_liquidity_baseline_span_ms`
- `cascade_max_liquidity_snapshot_gap_ms`
- `cascade_window_ms`
- `cascade_baseline_windows`
- `cascade_min_oi_drop_pct`
- `cascade_max_age_ms)

خروجی فقط در `lessons["14"]` قرار می‌گیرد. هیچ وزن، نمرهٔ بازار، رأی خرید/فروش، تغییر candidate یا سفارش ایجاد نمی‌کند. در runner بالادستی نیز Genesis فقط evidence می‌سازد و تصمیم نهایی را هماهنگ‌کننده می‌گیرد.

## ۶. تست و پذیرش

### تست‌های واحد
تست‌های fixture-based موارد زیر را پوشش می‌دهند:
- وجود هر سه مؤلفه و rule outcome؛
- feed ناقص، event ID مفقود/متعارض و source mismatch؛
- OI بیرون lookback و واحد ناسازگار؛
- available time نامعتبر؛
- حداقل نمونه و span baseline نقدشوندگی؛
- هویت اشتباه ابزار، ترتیب نامعتبر و gap؛
- عبور تنظیمات از run_advanced و حفظ SHADOW_ONLY.

### تست تاریخی آرشیوی
تست جداگانه، سه فایل Parquet واقعی را دانلود و می‌خواند، SHA-256 محلی را چاپ می‌کند، OI را point-in-time می‌سازد و L2 را با sequence کنترل‌شده replay می‌کند. از آنجا که liquidation feed sampled است، تست نباید فرضیهٔ cascade را تأیید کند؛ معیار موفقیت آن این است که دادهٔ واقعی با محاسبهٔ معتبر پردازش شود، محدودیت پوشش آشکار بماند و Genesis از صدور رأی خودداری کند.

**وضعیت نمره:** فقط پس از موفقیت CI واحد، تست آرشیو تاریخی و ZIP Audit و ثبت اجرای آن‌ها در رجیستری مجاز است. نمرهٔ درس کیفیت پیاده‌سازی/ممیزی است، نه احتمال سود یا عملکرد پیش‌بینی.

## ۷. محدودیت‌های باز

- فید liquidation نمونه‌برداری‌شده است و تمام لیکوییدیشن‌های بازار را پوشش نمی‌دهد.
- Mark Price، Index Price، margin tier و trigger واقعی هر venue هنوز در این موتور بازسازی نمی‌شوند.
- تأیید چندvenue و causal identification انجام نمی‌شود.
- کالیبراسیون آستانه‌ها و ارزیابی walk-forward خارج از نمونه برای این قاعده هنوز لازم است.
- تا زمانی که پوشش کامل و معتبر در دسترس نباشد، نتیجه باید unknown بماند.

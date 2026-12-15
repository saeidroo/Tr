# کاتالوگ منابع تاریخی ورودی Storm Genesis

**نسخه:** v1  
**وضعیت:** کاتالوگ و مسیر جایگزین‌ها ثبت شده؛ هیچ provider جدیدی به‌صورت زنده متصل نشده است.  
**سیاست اجرا:** `HISTORICAL_DATA_ONLY / LIVE_GATEWAY_DEFERRED / SHADOW_ONLY`

## هدف

برای اینکه کمبود یا قطع یک آرشیو باعث توقف بی‌دلیل کل جریان نشود، هر درس تا جای ممکن چند منبع تاریخی جایگزین دارد. این جایگزین‌ها به معنی ادغام داده‌ها نیستند؛ هر فایل با هویت منبع، venue، instrument، واحد، timezone، بازهٔ زمانی، checksum و مدل دسترس‌پذیری رکوردها مستقل می‌ماند. یک سری OHLCV از دو provider به‌صورت ردیف‌های درهم‌آمیخته ساخته نمی‌شود.

## کد اجرایی

- `backend/learning/storm_genesis_source_catalog.py`
  - `PROVIDERS`: فهرست providerها، نوع آرشیو، datasetهای قابل پشتیبانی و محدودیت‌ها.
  - `LESSON_SOURCES`: ترتیب جایگزین‌های تاریخی برای درس‌های ۱ تا ۶۴.
  - `build_historical_source_plan()`: برنامهٔ منابع هر درس را می‌سازد؛ شبکه را فراخوانی یا ادعای اتصال نمی‌کند.
  - `validate_archive_manifest()`: manifest فایل محلی را از نظر provider/dataset، checksum، زمان‌بندی، timezone و حالت تاریخی بررسی می‌کند.
  - `resolve_historical_archive_fallback()`: با اولویت تعیین‌شدهٔ همان درس، اولین آرشیو دارای پوشش معتبر را انتخاب می‌کند؛ زمان دریافت خود فایل را با زمان قابل‌دانستن تک‌تک رکوردها یکی نمی‌گیرد و فیلتر point-in-time ردیف‌ها را الزامی اعلام می‌کند. فایل را دانلود/باز/هش نمی‌کند و providerها را ادغام نمی‌کند.
- `tests/test_storm_genesis_source_catalog.py`: پوشش همهٔ ۶۴ درس، fallbackها، درس‌های داخلی، manifest نامعتبر و ممنوعیت دادهٔ زنده.

## منابع قابل استفاده و دامنه

| منبع | دامنهٔ دادهٔ تاریخی | کاربردهای Genesis | محدودیت اصلی |
|---|---|---|---|
| Binance Vision | Kline، AggTrades، برخی آرشیوهای Futures و BookDepth | OHLCV، معاملات، breadth، فشار عمق و مشتقاتِ موجود در آرشیو | checksum ناشر قابل بررسی است؛ BookDepth باندی جایگزین raw L2 نیست؛ universe تاریخی کامل تضمین نمی‌شود |
| Bybit Public Historical Archive | معاملات Spot/Linear، Funding، OI و Liquidations در آرشیوهای موجود | cross-venue، مشتقات، معاملات و لیکوییدیشن | schema، instrument و پوشش هر آرشیو باید جداگانه بررسی شود |
| Tardis CSV | trades، L2، snapshot دفتر سفارش، quotes، derivative ticker، options chain و liquidations | درس‌های ریزساختار، سفارش، مشتقات، اختیار و تاب‌آوری نقدشوندگی | پوشش وابسته به exchange/symbol/date/channel؛ فایل‌ها بر اساس local arrival تقسیم می‌شوند؛ ترتیب capture باید حفظ شود؛ دسترسی کامل ممکن است پولی باشد |
| CryptoStruct archive | آرشیو L2 و trades دریافت‌شده | order flow و execution | فقط فایل‌های واقعاً دریافت‌شده و schema-audited؛ نام provider به‌تنهایی کافی نیست |
| CoinGecko historical | قیمت، market cap، volume و metadata تاریخی | OHLCV تجمیعی، breadth، قدرت نسبی و عرضه | عمق و granularity تابع asset و پلن؛ جایگزین tick یا exchange-native data نیست |
| CoinPaprika historical | ticker، OHLCV، metadata و coin events | منبع مستقل تجمیعی برای مقایسهٔ بازار | تاریخچه و OHLCV محدودیت پلن جدا دارند |
| Coin Metrics Community | بخشی از network metrics و reference rates | فعالیت on-chain و دادهٔ شبکه | subset رایگان است و پوشش تاریخ/دارایی/metric محدودیت دارد |
| DefiLlama | historical TVL، chain/protocol breakdown، stablecoin charts و قیمت تاریخی توکن | TVL، فعالیت پروتکل و زمینهٔ عرضهٔ استیبل‌کوین | TVL به معنی جریان صرافی یا مالکیت wallet نیست |
| FRED / ALFRED | سری‌های کلان و vintage/revision تاریخی | نرخ بهره، تورم، نقدینگی و رویدادهای اقتصاد کلان | برای جلوگیری از نگاه به آینده باید vintage موجود در زمان تصمیم انتخاب شود؛ برخی روش‌های API به کلید نیاز دارند |
| GDELT archive | رویداد و metadata خبر جهانی | زمینهٔ ژئوپلیتیک و رویدادهای عمومی | آرشیو کامل اخبار رمزارز نیست و جایگزین آرشیو مقالهٔ ناشر برای درس‌های ۵۶ تا ۶۴ نمی‌شود |
| Alternative.me Fear & Greed archive | فقط ردیف‌های تاریخی واقعاً ذخیره‌شده | زمینهٔ sentiment عمومی | شاخص، دادهٔ خام شبکه اجتماعی یا sentiment خبر نیست |
| آرشیوهای دستی timestamped | اخبار، شبکه‌های اجتماعی، token unlock، universe تاریخی، تقویم اقتصادی، انتقال on-chain و وزن واقعی پرتفوی | پرکردن حوزه‌هایی که provider عمومی یا تاریخچهٔ کامل ندارند | فقط snapshot نسخه‌دار و زمان‌دار؛ دادهٔ فعلی نباید به گذشته نسبت داده شود |

## ترتیب جایگزین بر اساس درس

کد `LESSON_SOURCES` مرجع ماشینی است. چند نکتهٔ مهم:

- درس‌های ۲ تا ۷، ۱۱، ۱۲، ۲۱، ۲۶ تا ۲۸، ۳۲، ۴۶ و ۵۹ برای OHLCV چند گزینهٔ تاریخی دارند.
- درس‌های ۸، ۱۳، ۳۸، ۴۳ و ۴۹ برای L2/trades از Tardis و آرشیوهای CryptoStruct و در جاهای مناسب Binance استفاده می‌کنند.
- درس‌های ۹، ۱۴، ۳۶، ۳۹، ۴۱، ۴۲، ۴۷ و ۵۱ چند مسیر آرشیوی مشتقات دارند.
- درس ۳۷ در حال حاضر فقط Tardis را به‌عنوان مسیر شناخته‌شدهٔ options_chain دارد؛ منبع دوم را جعل نمی‌کنیم.
- درس ۱۰ و ۲۸ برای جلوگیری از survivorship bias به snapshot واقعی universe در تاریخ نیاز دارند؛ CoinGecko/CoinPaprika به‌تنهایی تضمین‌کنندهٔ membership تاریخی کامل نیستند.
- درس ۱۷ به آرشیو واقعی شبکه اجتماعی نیاز دارد؛ Fear & Greed فقط یک شاخص کمکی مستقل است.
- درس ۱۸ به نسخه‌های تاریخی token supply/vesting/unlock نیاز دارد؛ برنامهٔ unlock فعلی را نباید به گذشته تعمیم داد.
- درس ۲۳ از Coin Metrics و DefiLlama برای metricهای شبکه/TVL استفاده می‌کند؛ انتقال wallet و برچسب صرافی به آرشیو مستقل نیاز دارد.
- درس ۲۹ فقط از snapshot واقعی وزن پرتفوی استفاده می‌کند؛ OHLCV عمومی جایگزین آن نیست.
- درس‌های ۵۶ تا ۶۴ برای ممیزی مقاله به آرشیو آفلاین publisher/RSS نیاز دارند. GDELT فقط زمینهٔ event است و به‌جای خبر دارای publication/first-seen metadata قبول نمی‌شود.
- درس‌های هماهنگ‌کننده/تجمیعی مثل ۲۰، ۲۵، ۳۰، ۳۵، ۴۰، ۴۵، ۴۸، ۵۰، ۵۳، ۵۵ و ۶۰ provider بازار مستقل ندارند؛ ورودی آن‌ها evidence درس‌های دیگر است.

## قانون fallback

1. ابتدا provider اول فقط در صورت وجود آرشیو واقعی و manifest معتبر بررسی می‌شود.
2. اگر فایل وجود نداشت، schema آن ناسازگار بود، checksum نداشت یا پوشش زمانی کافی نبود، provider بعدی بررسی می‌شود.
3. fallback نباید منبع را بی‌صدا عوض کند؛ source_id و venue در خروجی حفظ می‌شوند.
4. برای مقایسهٔ چند منبع، هر منبع جداگانه replay می‌شود و بعد با event/evidence identity مناسب مقایسه می‌شوند.
5. تکرار یک event بین دو provider نباید دو رویداد مستقل شمرده شود.
6. استقلال مالکیتی providerها فقط از تعداد source_id نتیجه نمی‌شود و تا زمان احراز مستقل `not_verified` باقی می‌ماند.
7. نبود منبع کافی، نتیجه را `partial` یا `insufficient_data` نگه می‌دارد؛ نباید برای عبور از درس، دادهٔ ساختگی یا زنده وارد شود.

## وضعیت واقعی این مرحله

- کاتالوگ provider و fallback برای هر ۶۴ درس در کد ثبت شده است.
- resolver جایگزین، آرشیو فاقد پوشش را رد می‌کند و سراغ provider بعدی می‌رود. زمان دانلود آرشیو ممکن است از زمان تصمیم تاریخی جدیدتر باشد؛ این موضوع به‌تنهایی داده را رد نمی‌کند، اما adapter موظف است هر رکورد را با available_at خودش فیلتر کند. حوزه‌های کمکی درس ۱۳ (capital flow) و درس ۵۲ (news-event context) از دامنهٔ اصلی جدا هستند.
- اعتبارسنجی manifest آرشیو محلی به کد افزوده شده است.
- این مرحله هنوز downloader، API client یا importer جدیدی را اجرا نمی‌کند؛ هیچ منبعی صرفاً با ثبت در کاتالوگ «متصل» یا «دریافت‌شده» محسوب نمی‌شود.
- مرحلهٔ بعد باید adapterهای آفلاین را به‌ترتیب دامنه تکمیل کند: اول OHLCV/universe، سپس derivatives/trades/L2، سپس on-chain/macro/news.
- تا پایان replay و آزمون تاریخی هر درس، Genesis در `SHADOW_ONLY` باقی می‌ماند و `genesis_score=null` و `verdict=UNKNOWN` است.

## مستندات رسمی مرجع

- Binance Public Data: https://github.com/binance/binance-public-data
- Tardis downloadable CSV: https://docs.tardis.dev/downloadable-csv-files
- CoinGecko API: https://www.coingecko.com/en/api
- CoinPaprika API: https://coinpaprika.com/api
- Coin Metrics Community: https://github.com/coinmetrics/product-docs/blob/master/docs/packages/coin-metrics-community-data.md
- DefiLlama API: https://api-docs.defillama.com/
- FRED API: https://fred.stlouisfed.org/docs/api/fred/
- GDELT data: https://www.gdeltproject.org/data.html

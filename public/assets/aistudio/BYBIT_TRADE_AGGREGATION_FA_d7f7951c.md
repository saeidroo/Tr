# تبدیل آرشیو معاملات Bybit به داده قابل استفاده برای Storm Genesis

## مسیر داده

1. فایل آرشیو دستی Bybit با فرمت CSV یا CSV.GZ به تیک استاندارد تبدیل می‌شود.
2. تیک‌ها بر اساس زمان UTC به کندل‌های OHLC تجمیع می‌شوند.
3. حجم و تعداد کل معاملات، خرید و فروش جداگانه حفظ می‌شوند.
4. کندل‌ها با importer موجود در مخزن به جدول `genesis_ohlcv` وارد می‌شوند.
5. migration افزایشی metadata معاملات و زمان دسترسی را به همان ردیف متصل می‌کند؛ اتصال فقط با تطبیق دقیق هویت دارایی، نماد، بازه، منبع، بازار، صرافی و ارز مظنه انجام می‌شود.

## نمونه اجرا

نرمال‌سازی آرشیو خطی Bybit:

```bash
python -m backend.learning.storm_genesis_archive_adapters raw_bybit.csv.gz normalized_trades.csv --provider bybit --asset-id bitcoin --symbol BTCUSDT --quote USDT --market-type linear
```

تجمیع به کندل یک‌دقیقه‌ای:

```bash
python -m backend.learning.storm_genesis_bybit_aggregation normalized_trades.csv genesis_bybit_1m.csv --timeframe 1m --market-type linear
```

ورود به پایگاه تاریخی موجود و اتصال metadata:

```bash
python -m backend.learning.storm_genesis_import genesis_bybit_1m.csv --db data/historical/storm_genesis_history.sqlite3 --source bybit_public_trade_archive --timeframe 1m --market-type linear --venue BYBIT --quote USDT
python -m backend.learning.storm_genesis_availability_migration --db data/historical/storm_genesis_history.sqlite3 --csv genesis_bybit_1m.csv
```

## قواعد صحت داده

- زمان معاملات مشتقه در آرشیو عمومی Bybit به ثانیه با بخش اعشاری و زمان معاملات Spot به میلی‌ثانیه تبدیل می‌شود.
- ترتیب OHLC بر اساس timestamp و سپس ترتیب ردیف اصلی فایل تعیین می‌شود.
- `side` سمت taker است؛ تعداد معاملات و حجم سمت buy/sell جداگانه محاسبه می‌شوند.
- در Spot و Linear، `size/volume` با واحد `base_asset` نگهداری می‌شود.
- در Inverse، مقدار خام قرارداد با واحد `quote_contract_units` حفظ می‌شود؛ ستون‌های `volume` و `buy/sell_volume` خالی می‌مانند تا قرارداد به اشتباه به حجم دارایی پایه تبدیل نشود.
- تعداد کل معاملات باید برابر مجموع شمارش buy و sell باشد. برای واحد base نیز حجم خرید و فروش باید با مقدار quantity همان سمت سازگار باشد.
- شناسه معامله تکراری رد می‌شود. ردیف با نماد/بازار/منبع متفاوت رد می‌شود و شناسه آن نباید ردیف معتبر بعدی را آلوده کند.
- فایل خالی یا خروجی بدون کندل معتبر نمی‌تواند به‌عنوان ورود موفق metadata گزارش شود.
- `available_at` پایان کندل است و از timestamp اجرای معاملات ساخته می‌شود؛ زمان دریافت واقعی از صرافی نیست و به‌تنهایی تضمین point-in-time دقیق نمی‌دهد.
- پشتیبانی importer فعلی برای این مسیر: `1m, 5m, 15m, 1h, 1d`. تجمیع‌کننده بازه‌های بیشتری دارد، اما importer فعلی آن‌ها را نمی‌پذیرد.

## وضعیت آزمون و محدودیت

آزمون یکپارچه با آرشیو مصنوعی و مطابق ساختار فایل Bybit اجرا می‌شود و تمام مسیر normalizer → aggregator → importer → SQLite → metadata migration را برای Linear و Inverse بررسی می‌کند. این آزمون، صحت قرارداد داده و اتصال کدها را ثابت می‌کند؛ جایگزین پردازش یک فایل واقعی آرشیو کامل Bybit نیست.

در حال حاضر:
- importer در مخزن Genesis نگهداری می‌شود.
- مسیر تبدیل و ذخیره‌سازی در آزمون یکپارچه قابل اجراست.
- هیچ دانلود خودکار، API زنده، WebSocket یا polling اضافه نشده است.
- مسیر آرشیوهای Spot و Linear از reader تاریخی به payload موتور Genesis و اجرای Shadow-only متصل شده و روی آرشیو واقعی 2025-06-02 آزمایش شده است.
- امتیاز نهایی هنوز فعال نیست: `genesis_score=null` و `verdict=UNKNOWN` تا کالیبراسیون و اعتبارسنجی out-of-sample کامل شود.
- مسیر Inverse در SQLite ثبت و صحت واحد قراردادهای آن بررسی می‌شود، اما تا اثبات تبدیل تاریخی قرارداد به دارایی پایه وارد درس‌های OHLCV نمی‌شود.


## اتصال کنترل‌شده به ورودی درس‌های Genesis

ماژول `backend/learning/storm_genesis_history_reader.py` مسیر خواندن از همان جدول فعلی `genesis_ohlcv` را به ورودی درس‌های Genesis اضافه می‌کند؛ پایگاه‌داده یا موتور جدیدی ساخته نمی‌شود.

نمونه استفاده پس از ورود داده و اجرای migration:

```python
from backend.learning.storm_genesis_history_reader import load_historical_lesson_payload
from backend.learning.storm_genesis_consensus import run_full_genesis_evidence

loaded = load_historical_lesson_payload(
    "data/historical/storm_genesis_history.sqlite3",
    asset_id="bitcoin",
    timeframe="1m",
    observed_at_ms=OBSERVATION_TIME_UTC_MS,
    quote="USDT",
    market_type="spot",
    source="bybit_public_trade_archive",
    venue="BYBIT",
)

if loaded["status"] == "available" and loaded["lesson_execution_allowed"]:
    genesis_result = run_full_genesis_evidence(loaded["payload"])
```

قفل اجرای درس‌ها عمدی است: اگر حتی یک شکاف زمانی، ردیف نامعتبر، یا سابقهٔ فاقد metadata معتبر در مسیر انتخاب‌شده وجود داشته باشد، reader وضعیت `partial` می‌دهد و `payload=None` برمی‌گرداند. ردیف‌های خارج از زمان مشاهده حذف می‌شوند؛ هیچ کندلی ساخته یا gap پر نمی‌شود. انتخاب منبع و venue نیز جداگانه است و ردیف‌های دو منبع یا دو صرافی در یک سری زمانی ادغام نمی‌شوند.

در حال حاضر reader فقط OHLCV با واحد حجم `base_asset` از بازارهای Spot و Linear را به payload کندل‌های درس‌های 1 تا 15 نگاشت می‌کند. بازار Inverse با واحد `quote_contract_units` عمداً از این ورودی کنار گذاشته می‌شود؛ بدون مشخصات رسمی multiplier تبدیل قرارداد به دارایی پایه مجاز نیست. معامله‌های Bybit به‌تنهایی order book، عمق بازار، funding، open interest یا liquidation history تولید نمی‌کنند؛ بنابراین درس‌هایی که این شواهد مستقل را لازم دارند از این مسیر تغذیه نمی‌شوند.

`available_at` خروجی فعلی برابر پایان کندل ساخته‌شده از timestamp اجرای معامله است. این مقدار زمان دریافت واقعی از سرور صرافی نیست؛ `receive_time_available=false` حفظ می‌شود و دقت بازپخش تاریخی به همین proxy محدود است. برای اثبات point-in-time با دقت دریافت/انتشار واقعی، آرشیوی لازم است که timestamp انتشار یا دریافت هر رکورد را جداگانه نگه داشته باشد.

## مرز آزمون‌ها و وضعیت اتصال

مسیر داده اکنون از آرشیو واقعی هم عبور داده شده است. نتایج تأییدشده برای روز UTC برابر با 2025-06-02:

| بازار | معاملات پذیرفته‌شده | خرید / فروش | حجم یا مقدار خرید | حجم یا مقدار فروش | کندل 1m |
|---|---:|---:|---:|---:|---:|
| Bybit Spot BTCUSDT | 674,556 | 339,643 / 334,913 | 4,264.394443 BTC | 4,550.306576 BTC | 1,440 |
| Bybit Linear BTCUSDT | 1,389,947 | 691,401 / 698,546 | 38,987.021 BTC | 40,900.555 BTC | 1,440 |
| Bybit Inverse BTCUSD | 8,400,911 | 4,167,151 / 4,233,760 | 276,528,878 quote-contract units | 269,169,879 quote-contract units | 1,440 |

در هر سه آرشیو، پردازش واقعی صفر معاملهٔ ردشده و سلامت SQLite برابر `ok` ثبت کرده است. Spot و Linear به reader رسیده‌اند و reader اجرای درس‌ها را مجاز دانسته است. Inverse به‌درستی با وضعیت `unsupported_quantity_unit` متوقف می‌شود؛ مقدار قرارداد به‌عنوان BTC گزارش یا تبدیل نشده است.

اصلاح مسیر دادهٔ Lesson 4 اکنون فیلدهای `taker_buy_base_volume`، `taker_sell_base_volume`، `buy_trade_count` و `sell_trade_count` را از SQLite تا موتور حفظ می‌کند. کنترل جمع خرید و فروش با حجم کل و جمع تعداد خرید و فروش با `trade_count` انجام می‌شود. در صورت دادهٔ ناقص یا ناسازگار، وضعیت به partial تنزل می‌کند و اعداد ناقص به‌عنوان شواهد کامل پذیرفته نمی‌شوند. این تغییر اخیر پس از آخرین اجرای موفق CI ثبت شده و برای تأیید نهایی به اجرای تازهٔ workflowها نیاز دارد.

گزارش واقعی پس از اصلاح metadata درس 15، `time_valid=true` و `lesson_15_passed=true` را نشان داد. کدهای abstention شناخته‌شدهٔ درس‌های 10، 11 و 12 نیز دیگر به‌اشتباه به‌عنوان status نامعتبر علامت‌گذاری نمی‌شوند.

با وجود اتصال واقعی داده، امتیاز نهایی همچنان عمداً مسدود است: کالیبراسیون و out-of-sample، اعتبارسنجی walk-forward، و پوشش شواهد برخی درس‌ها هنوز کامل نشده‌اند. همهٔ اجراها `SHADOW_ONLY` باقی می‌مانند؛ `genesis_score=null`، `verdict=UNKNOWN`، سفارش واقعی غیرفعال و Radar بدون تغییر است. این پل، مدل نظارت‌شدهٔ قدیمی V23.0.332 را تغییر نمی‌دهد.


Reader در بخش point-in-time فقط سه مدل زمانی شناخته‌شدهٔ کندل را می‌پذیرد: `candle_close_utc`، `exchange_candle_close_timestamp` و `bar_close_from_execution_timestamp_proxy`. صرف داشتن یک عدد timestamp یا نوشتن یک برچسب دلخواه برای اثبات زمان دسترسی کافی نیست. نقص metadata در همان stream انتخاب‌شده باعث `partial` و `payload=None` می‌شود؛ نقص یک stream دیگر، stream سالم انتخاب‌شده را بی‌دلیل متوقف نمی‌کند.


## اعتبارسنجی آرشیو واقعی Bybit با GitHub Actions

برای اینکه آزمون فقط به fixture مصنوعی محدود نماند، workflow دستی زیر اضافه شده است:

`.github/workflows/bybit-real-archive-validation.yml`

مراحل اجرا در GitHub:
1. وارد تب Actions مخزن شوید.
2. workflow با نام `Bybit real historical archive validation` را انتخاب کنید.
3. `Run workflow` را بزنید.
4. نوع بازار، نماد، quote، شناسهٔ دارایی و تاریخ UTC را مشخص کنید.
5. برای نخستین اجرا، نمونهٔ پیش‌فرض BTCUSDT Spot در تاریخ 2025-06-02 مناسب است.

این workflow با اجرای دستی کار می‌کند و پس از تغییرات مرتبط در کد ورودی، تاریخچه‌خوان یا موتور بنیادین نیز به‌صورت خودکار برای نمونهٔ پیش‌فرض اجرا می‌شود. فقط یک فایل روزانهٔ آرشیوی از مسیر عمومی Bybit دریافت می‌شود؛ هیچ API زنده، WebSocket یا polling وجود ندارد. پس از بررسی gzip و SHA-256، فایل از نرمال‌ساز، تجمیع‌کننده، Importer، migration، کنترل یکپارچگی SQLite و history reader عبور می‌کند. اگر تاریخچه پیوسته و معتبر باشد، موتور واقعی Genesis در Shadow-only اجرا می‌شود؛ در صورت شکاف یا metadata ناقص، reader اجرای درس‌ها را متوقف و علت را ثبت می‌کند.

برای آرشیوهای مشتقه نیز workflow جداگانهٔ `.github/workflows/bybit-derivatives-archive-validation.yml` ایجاد شده و Linear و Inverse را جداگانه پردازش می‌کند تا واحدهای بازار با هم مخلوط نشوند.

Artifact خروجی شامل فایل خام آرشیو، CSV نرمال‌شده، کندل‌ها، SQLite و گزارش JSON است و ۱۴ روز در GitHub Actions نگه داشته می‌شود. workflow فقط با اجرای دستی شروع می‌شود و در هر اجرا فقط یک نماد و یک روز را پردازش می‌کند.

اسکریپت اجرایی:
`scripts/validate_bybit_archive_e2e.py`

گزارش نهایی `bybit-genesis-e2e-report.json` تعداد معاملات خام، معاملات پذیرفته/ردشده، تعداد کندل‌ها، جمع خرید/فروش، واحد حجم، وضعیت SQLite، شکاف‌های تاریخی و وضعیت اجرای Genesis را جداگانه ثبت می‌کند.


## منبع مکمل عمق بازار: Binance Vision BookDepth

برای درس ۱۳، مسیر آزمایشی جداگانه‌ای به آرشیو عمومی Binance USD-M اضافه شده است:

- مسیر آرشیو: `futures/um/daily/bookDepth/<SYMBOL>/<SYMBOL>-bookDepth-YYYY-MM-DD.zip`
- داده شامل snapshotهای عمق تجمعی در باندهای درصدی اطراف قیمت میانی است؛ در تست Genesis باندهای `-1%` و `+1%` برای محاسبهٔ عمق دو طرف انتخاب می‌شوند.
- این داده، سطوح خام قیمت و سفارش‌های L2 نیست؛ بنابراین spread از آن استخراج یا حدس زده نمی‌شود.
- فایل ZIP و فایل `.CHECKSUM` ناشر قبل از پردازش بررسی می‌شوند. هش SHA-256 آرشیو نیز در metadata ذخیره می‌شود.
- برای جلوگیری از look-ahead، زمان دسترس‌پذیری به‌صورت محافظه‌کارانه «پایان روز UTC بعد از تاریخ آرشیو» در نظر گرفته می‌شود. این زمان، receive-time واقعی صرافی نیست و در گزارش با مدل `next_utc_day_end_conservative_publication_proxy` مشخص است.
- اگر جفت باندها ناقص باشد، داده تکراری یا شکاف زمانی داشته باشد، نتیجهٔ جزء عمق بازار `partial` می‌شود؛ درس ۱۳ فقط در صورت وجود سایر شواهد لازم می‌تواند کامل شود.
- این منبع فقط برای بازار USD-M استفاده شده و با دادهٔ Spot یا COIN-M مخلوط نمی‌شود.

در اجرای Linear، این آرشیو به `advanced_payload.bookdepth_rows` می‌رسد و در زیرساخت درس ۱۳، زیرکلید `book_depth_archive` ثبت می‌شود. نتیجهٔ این جزء به‌تنهایی امتیاز جهت‌دار تولید نمی‌کند و وضعیت کلی درس ۱۳ در صورت نبود سایر ورودی‌ها `partial` باقی می‌ماند.

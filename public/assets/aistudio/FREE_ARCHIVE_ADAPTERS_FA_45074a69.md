# Storm Genesis — Offline OHLCV archive adapters

این مرحله دو ورودی آرشیوی رایگان را به CSV استاندارد و قابل ممیزی تبدیل می‌کند:
- Kraken OHLCVT (فایل CSV بدون header یا ZIP)
- Binance Vision klines (CSV بدون header یا ZIP)

## Kraken

فرمت رسمی هر ردیف هفت ستون است:
timestamp, open, high, low, close, volume, trades

نمونه اجرا:

```bash
python -m backend.learning.storm_genesis_archive_adapters Kraken_XBTUSD_1.csv normalized_kraken.csv --asset-id bitcoin --symbol XBTUSD --quote USD --timeframe 1m
```

برای ZIP دارای چند CSV باید عضو درست را صریحاً تعیین کرد:

```bash
python -m backend.learning.storm_genesis_archive_adapters Kraken_OHLCVT.zip normalized_kraken.csv --asset-id bitcoin --symbol XBTUSD --quote USD --timeframe 1m --zip-member XBTUSD_1.csv
```

## Binance Vision

تابع پایتونی:
- normalize_binance_vision_klines(...)

ستون‌های ۱۲گانهٔ Kline خوانده می‌شوند. timestampهای ثانیه، میلی‌ثانیه و میکروثانیه بر اساس اندازهٔ مقدار تشخیص داده می‌شوند. market_type باید صریحاً spot، linear یا inverse باشد.

نمونه:

```python
from backend.learning.storm_genesis_archive_adapters import normalize_binance_vision_klines

report = normalize_binance_vision_klines(
    "BTCUSDT-1m.zip",
    "normalized_binance.csv",
    asset_id="bitcoin",
    symbol="BTCUSDT",
    quote="USDT",
    timeframe="1m",
    market_type="spot",
)
```

## تضمین‌های داده

- هیچ درخواست شبکه، polling یا اتصال زنده انجام نمی‌شود؛ فایل آرشیو باید از قبل توسط اپراتور تهیه شده باشد.
- شناسه دارایی، نماد، quote، بازار و تایم‌فریم باید صریح باشند؛ adapter حدس نمی‌زند.
- کندل تکراری، OHLC نامعتبر، حجم منفی، timestamp نامنطبق و ساختار CSV اشتباه رد می‌شوند.
- فاصله‌های بدون معاملهٔ Kraken حفظ می‌شوند و کندل مصنوعی ساخته نمی‌شود.
- هر ردیف خروجی دارای available_at و availability_model است.
- برای Kraken، زمان دسترسی محافظه‌کارانه برابر پایان بازهٔ کندل است.
- برای Binance، زمان دسترسی از close_time فایل و دقت timestamp همان فایل محاسبه می‌شود.
- برای هر خروجی یک manifest شامل SHA-256 ورودی/خروجی، پوشش زمانی، شمارندهٔ رد/قبول و مدل زمان دسترسی ساخته می‌شود.

نکتهٔ سازگاری: importer فعلی V23.0.334 فقط تایم‌فریم‌های 1m، 5m، 15m، 1h و 1d را می‌پذیرد. adapter می‌تواند 30m، 4h و 12h را نیز نرمال کند، اما این سه تایم‌فریم تا گسترش محدودیت importer باید در staging بمانند.

## ورود به SQLite و ثبت زمان دسترسی

Adapterها ابتدا CSV و manifest می‌سازند. پس از بررسی manifest، فایل را با importer نسخهٔ V23.0.334 وارد کن و سپس migration افزوده را اجرا کن تا زمان دسترسی هر ردیف در همان جدول OHLCV ذخیره شود.

نمونه برای Kraken:

```bash
python -m backend.learning.storm_genesis_import normalized_kraken.csv --db data/historical/storm_genesis_history.sqlite3 --source kraken_ohlcvt_archive --timeframe 1m --market-type spot --venue KRAKEN --quote USD
python -m backend.learning.storm_genesis_availability_migration --db data/historical/storm_genesis_history.sqlite3 --csv normalized_kraken.csv
```

نمونه برای Binance:

```bash
python -m backend.learning.storm_genesis_import normalized_binance.csv --db data/historical/storm_genesis_history.sqlite3 --source binance_vision --timeframe 1m --market-type spot --venue BINANCE --quote USDT
python -m backend.learning.storm_genesis_availability_migration --db data/historical/storm_genesis_history.sqlite3 --csv normalized_binance.csv
```

Migration فقط سه ستون nullable شامل trade_count، available_at و availability_model به جدول موجود اضافه می‌کند و index زمان دسترسی می‌سازد؛ دیتابیس جدیدی ایجاد نمی‌کند. اجرا تکرارپذیر است. اگر حتی یک ردیف CSV دقیقاً با یک کندل واردشده در SQLite تطبیق نکند، کل مرحلهٔ الصاق metadata rollback می‌شود.

نکته: importer اصلی داخل ZIP برنامه است و در این مخزن GitHub وجود ندارد؛ فرمان import بالا فقط در محیطی اجرا می‌شود که آن فایل برنامه حاضر باشد. migration جدید در این مخزن قرار دارد. هیچ ادعایی مبنی بر اتصال خودکار به اجرای کامل Genesis یا Radar وجود ندارد.

## تست

```bash
python -m pytest -q tests/test_storm_genesis_free_sources.py tests/test_storm_genesis_archive_adapters.py tests/test_storm_genesis_availability_migration.py
```

نتیجهٔ CI باید قبل از اعلام قبولی تست‌ها بررسی شود.


## Bybit public trade archive

یک مسیر آرشیوی سوم نیز اضافه شد: فایل‌های تاریخی معاملات عمومی Bybit به‌صورت CSV یا CSV.GZ. این adapter فقط فایلِ از قبل تهیه‌شده را می‌خواند و هیچ دانلود یا اتصال زنده‌ای انجام نمی‌دهد.

- بازارهای linear و inverse: ستون‌های timestamp، symbol، side، size، price و trdMatchID؛ زمان ورودی ثانیه با اعشار است.
- بازار spot: ستون‌های id، timestamp، price، volume و side؛ زمان ورودی میلی‌ثانیه است.
- نام ستون‌ها بررسی می‌شود؛ نماد باید دقیقاً با نماد درخواستی برابر باشد؛ قیمت و مقدار باید مثبت و محدود باشند؛ جهت معامله فقط buy یا sell پذیرفته می‌شود.
- واحد مقدار برای spot و linear برابر دارایی پایه ثبت می‌شود. در inverse مقدار با عنوان quote_contract_units نگهداری می‌شود و نباید با حجم دارایی پایه اشتباه گرفته شود.
- این خروجی «تیک معاملات» است، نه کندل OHLCV؛ بنابراین مستقیماً با importer کندل‌ها وارد جدول genesis_ohlcv نمی‌شود. ابتدا باید تجمیع تیک‌ها و قرارداد حجم هر بازار جداگانه پیاده‌سازی و آزموده شود.
- آرشیو عمومی زمان دریافت/ورود داده به سیستم را ارائه نمی‌کند. available_at فعلاً فقط proxy زمان اجرای معامله است و با برچسب execution_timestamp_proxy_not_receive_time مشخص می‌شود؛ این زمان را نباید برای ادعای دسترسی واقعی در همان لحظه یا بک‌تست فوق‌دقیق استفاده کرد.
- deduplication در این مرحله انجام نمی‌شود؛ trade_id و شماره ردیف مبدأ حفظ می‌شوند تا مرحلهٔ بعدی بتواند تکراری‌ها را با سیاست صریح بررسی کند.

نمونه استفاده:

```python
from backend.learning.storm_genesis_archive_adapters import normalize_bybit_public_trades

report = normalize_bybit_public_trades(
    "BTCUSDT2020-03-25.csv.gz",
    "bybit_btcusdt_trades.csv",
    asset_id="bitcoin",
    symbol="BTCUSDT",
    quote="USDT",
    market_type="linear",
)
```

برای آرشیو spot مقدار market_type را spot و برای قرارداد معکوس inverse قرار بده. asset_id، symbol و quote باید صریح باشند.

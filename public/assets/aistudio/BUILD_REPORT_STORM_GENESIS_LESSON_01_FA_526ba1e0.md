# گزارش پیاده‌سازی درس ۱ Storm Genesis — V23.0.334

## عنوان
`MARKET_STRUCTURE_AND_EXCHANGE_MICROSTRUCTURE`

## ممیزی پیش از کدنویسی
در سورس V23.0.334 قابلیت‌های متعددی از ریزساختار از قبل وجود داشتند: دریافت و نگهداری order book در Binance/Bybit، محاسبه spread و depth، trade-flow، cross-venue sequence، freshness checks و evidence coverage. بنابراین این تحویل آن اجزا را دوباره‌نویسی نمی‌کند و هیچ تغییر رفتاری در Scout/Radar نمی‌دهد.

## فایل جدید
`backend/learning/storm_genesis_market_structure.py`

ماژول pure و بدون شبکه برای استانداردسازی مشاهدهٔ یک instrument:
- هویت مستقل شامل venue، symbol، instrument type، base، quote، settlement و contract id.
- جداسازی Spot، Linear Perpetual، Inverse Perpetual و Dated Future.
- اعتبارسنجی timestamp، stale/future order book، book خالی و locked/crossed book.
- پاک‌سازی level نامعتبر و تجمیع قیمت تکراری همراه شمارش داده ردشده.
- محاسبه best bid/ask، mid، spread bps، microprice، microprice edge، quote depth و depth imbalance.
- محاسبه buy/sell quote notional و taker imbalance از سمت تهاجمی گزارش‌شده توسط venue.
- داده مفقود یا نامعتبر با مقدار ساختگی جایگزین نمی‌شود.

## ایمنی و معماری
- هیچ درخواست REST/WebSocket یا شبکه آغاز نمی‌کند.
- `score=null`, `score_contribution=0`, `entry_ready=false`, `real_orders_enabled=false`.
- در sidecar، خروجی Lesson 1 از `run_foundation` به `run_full_genesis_evidence` منتقل می‌شود، اما فقط وقتی `foundation_payload` سه ورودی `instrument`، `orderbook` و `microstructure_observed_at_ms` را داشته باشد. به Scout/Radar production متصل نیست و نمی‌تواند membership، ترتیب، score یا تعداد candidateها را تغییر دهد.
- مدل پایه ۱۳ ویژگی OHLC بدون تغییر است؛ این خروجی برای Extended Model آینده نگهداری می‌شود.
- خروجی توصیفی است، نه پیش‌بینی جهت یا اثبات علیت.

## اصلاحات ممیزی تکمیلی — ۳۰ نوامبر ۲۰۲۶
- شناسهٔ `instrument_identity_key` در هر ردیف معامله، هرگاه موجود باشد، بررسی می‌شود. ردیف با هویت خالی یا هویت نماد دیگر از taker-flow کنار گذاشته می‌شود؛ batch مخلوط `partial` و batch کاملاً بیگانه `instrument_mismatch` گزارش می‌کند.
- اجرای Lesson 1 در `run_foundation` از وجود OHLCV مستقل شد. حتی اگر bars یا interval برای Lessons 2–5 موجود نباشد، Lesson 1 با سه ورودی مستقل خودش ارزیابی می‌شود و نتیجه‌اش در `lesson_1_market_structure` باقی می‌ماند.

## آزمون و راستی‌آزمایی
- فایل اختصاصی `tests/test_storm_genesis_market_structure.py`: **۳۰ تابع test**.
- تست خط لولهٔ `test_lesson_1_runs_independently_when_ohlcv_bars_are_missing` نیز جدایی Lesson 1 از شرط bars را پوشش می‌دهد.
- GitHub Actions run `46367242942` روی commit `bfe1cda9840cee13f2ec5a1aa086f2222ac71e86`: **۳۸۰ passed in 0.82s** با Python 3.11.
- این نتیجهٔ unit/regression با fixture است؛ feed زنده، snapshot/delta sequence واقعی، UI، مسیر production Radar یا ارسال سفارش را تأیید نمی‌کند.

## وضعیت تحویل و محدودیت باقی‌مانده
کد Lesson 1 اکنون در sidecar runner به‌صورت شرطی قابل فراخوانی است. اتصال واقعی adapterهای Binance/Bybit در V23 به `foundation_payload` هنوز ثابت نشده؛ ماژول عمومی نیز خودش snapshot synchronization، sequence gap و checksum صرافی را اعتبارسنجی نمی‌کند. بنابراین Lesson 1 از نظر کد و regression **PASS**، اما از نظر feed زنده و production integration **PARTIAL / BLOCKED / SHADOW_ONLY** است. این خروجی هیچ مجوز ورود معامله یا امتیاز جهت‌دار تولید نمی‌کند.

# درس ۲۲ — سلامت قیمت بین صرافی‌ها و تشخیص واگرایی بازار

وضعیت: کد اجرایی در backend/learning/storm_genesis_research.py ثبت شده است.

## هدف
بررسی اینکه قیمت و مظنهٔ یک ابزار در چند venue در یک بازهٔ زمانی نزدیک و با هویت یکسان سازگارند یا خیر.

## ورودی
هر snapshot باید venue_id، instrument_id، quote_currency، source_id، timestamp_ms، available_at_ms، bid و ask داشته باشد. برای بازکردن کنترل mark/index، mark_price و index_price نیز باید از همان venue و snapshot ارائه شوند.

policy صریح:
- min_venues؛
- max_age_ms و max_snapshot_skew_ms؛
- max_mid_dispersion_bps؛
- max_spread_bps؛
- max_mark_index_deviation_bps.

## محاسبات
- mid هر venue؛
- spread به basis point؛
- dispersion بین بیشترین و کمترین mid نسبت به median؛
- انحراف mark از index؛
- freshness، time skew، duplicate venue و هویت instrument/quote.

اگر حداقل تعداد venueها یا پوشش mark/index حاضر نباشد، نتیجه partial است. دادهٔ ناسازگار باعث تأیید مصنوعی نمی‌شود و stance نهایی unknown می‌ماند.

## تفسیر
مظنه‌های هم‌ساز در محدودهٔ policy از کیفیت مشاهدهٔ بازار پشتیبانی می‌کنند. واگرایی یا spread/mark-index بالاتر از حد، evidence ریسک سلامت قیمت است؛ این خروجی جهت روند را پیش‌بینی نمی‌کند.

## محدودیت
کد موجودی نقدینگی، اجرای واقعی سفارش، latency شبکه، اصالت رمزنگاری‌شدهٔ provider یا امکان آربیتراژ را اثبات نمی‌کند. دادهٔ صرافی‌ها باید از adapterهای واقعی و دارای timestamp تأمین شود.

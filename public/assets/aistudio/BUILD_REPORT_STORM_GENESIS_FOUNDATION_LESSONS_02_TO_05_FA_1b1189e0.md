# گزارش ساخت اجرایی پایه Storm Genesis — درس‌های ۱ تا ۵

تاریخ: 2026-11-28
نسخهٔ منبع اعلام‌شده در پروژه: V23.0.334
وضعیت این بسته: مستقل، read-only و SHADOW_ONLY

## واقعیت مخزن

مخزن saeidroo/Sang در README اعلام می‌کند که سورس کامل برنامه هنوز به مخزن منتقل نشده و نسخهٔ مبنای README، V23.0.152 است. بنابراین این کد یک بستهٔ مستقل قابل اجرا در مخزن است؛ ادعای اتصال به برنامهٔ کامل V23.0.334 یا اجرای کل برنامه مطرح نمی‌شود.

## قابلیت‌های تحویل‌شده

- درس ۱: ماژول موجود storm_genesis_market_structure.py برای هویت instrument، دفتر سفارش، spread، depth، microprice و trade-flow.
- درس ۲: اعتبارسنجی OHLCV، تفکیک کندل بسته/باز، حذف دادهٔ آینده، گزارش duplicate و gap، هندسهٔ کندل و تجمیع تایم‌فریم فقط از کندل‌های کامل.
- درس ۳: بازده ساده، بازده تجمعی، میانگین، نوسان نمونه، downside deviation، maximum drawdown، historical VaR و CVaR. حداقل پیش‌فرض ۱۰۰ بازده برای وضعیت available؛ نمونهٔ کمتر insufficient_data باقی می‌ماند.
- درس ۴: حجم نسبی نسبت به median دوره‌های قبل، حجم مظنه در صورت موجود بودن، واگرایی توصیفی قیمت/حجم و ویژگی‌های نقدشوندگی فقط وقتی دادهٔ spread/depth تحویل شده باشد.
- درس ۵: swing high/low با تأیید پس از گذشت right bars؛ زمان تأیید timestamp بسته‌شدن کندل تأیید است تا pivot زودتر از زمان قابل‌دانستن آن منتشر نشود.

## اجرای محلی

از ریشهٔ مخزن:

python -m pytest -q tests/test_storm_genesis_foundation.py

ورودی JSON از stdin و خروجی JSON به stdout:

python -m backend.learning.storm_genesis_foundation < request.json > result.json

کلیدهای لازم: observed_at_ms, interval_ms, bars. هر bar باید open_time_ms, open, high, low, close, volume داشته باشد. برای point-in-time بسته بودن، close_time_ms یا interval_ms ضروری است.

ورودی اختیاری درس ۱: instrument, orderbook, microstructure_observed_at_ms، و در صورت موجود بودن trades.

## محدودیت‌های صریح

- هیچ دادهٔ کندلی، دفتر سفارش یا خبر به‌صورت ساختگی تولید نمی‌شود.
- هیچ مقدار گمشده‌ای پر نمی‌شود؛ gapها گزارش و کندل‌های resample ناقص حذف می‌شوند.
- هیچ مدل ML در این بسته آموزش داده نمی‌شود.
- هیچ verdict معاملاتی یا score یک تا ده تولید نمی‌شود؛ score_1_to_10=null.
- این کد candidateهای Radar را حذف، اضافه، مرتب یا تغییر امتیاز نمی‌دهد.
- هیچ سفارش واقعی یا paper order ایجاد نمی‌شود؛ فقط محاسبهٔ شواهد read-only است.
- نتیجهٔ تحلیل OHLCV به تنهایی wash trading، علت حرکت یا سفارش نهادی را اثبات نمی‌کند.

## آزمون

۲۲ تست مستقل برای اعتبارسنجی، duplicate، gap، کندل، resampling، VaR/CVaR، volume، swing confirmation، pipeline و CLI اجرا شد: 22 passed.

این نتیجه صرفاً مربوط به فایل تست جدید است، نه کل test suite پروژه و نه اجرای برنامهٔ کامل V23.0.334.

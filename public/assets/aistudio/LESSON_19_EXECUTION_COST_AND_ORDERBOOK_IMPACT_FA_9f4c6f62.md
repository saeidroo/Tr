# درس ۱۹ — هزینهٔ اجرای فرضی، spread و اثر عمق دفتر سفارش

وضعیت: کد اجرایی در backend/learning/storm_genesis_extended.py ثبت شده است.

## هدف
محاسبهٔ امکان‌پذیری اجرای فرضی یک مبلغ مشخص از روی دفتر سفارش؛ بدون ارسال، ثبت یا زمان‌بندی سفارش واقعی.

## ورودی
- snapshot دارای source_id، snapshot_id، ابزار، quote currency، timestamp و available time؛
- سطوح bid و ask با قیمت و مقدار base؛
- policy شامل مبلغ فرضی quote، کارمزد taker هر سمت، حداکثر هزینهٔ round-trip و max_age_ms؛
- در صورت نیاز، شناسهٔ ابزار و quote currency مورد انتظار.

## محاسبه
1. snapshot باید در زمان تصمیم در دسترس و تازه باشد.
2. bid باید نزولی و ask صعودی مرتب باشد؛ دفتر crossed یا نامعتبر رد می‌شود.
3. برای مبلغ یکسان، سمت خرید روی ask و سمت فروش روی bid به‌صورت سطح‌به‌سطح sweep می‌شود.
4. اگر عمق برای پرکردن مبلغ کامل کافی نباشد، خروجی partial و gate مسدود می‌شود؛ برون‌یابی عمق ممنوع است.
5. slippage هر دو سمت نسبت به mid، spread و دو کارمزد taker برای برآورد هزینهٔ round-trip جمع می‌شوند.
6. خروجی فقط با سقف هزینهٔ صریح policy مقایسه می‌شود.

## تفسیر
هزینهٔ داخل سقف، stance=supports در حوزهٔ امکان‌پذیری اجرا می‌دهد؛ بالاتر از سقف، stance=contradicts. این stance فقط مربوط به امکان‌پذیری اجرای فرضی است و رأی روند قیمت نیست. snapshot stale، ناقص یا با identity ناسازگار، رأی نمی‌دهد.

## محدودیت
این شبیه‌سازی latency، queue priority، market impact واقعی، تغییر دفتر سفارش پس از snapshot یا اجرای واقعی در venue را تضمین نمی‌کند. order_submitted=False باقی می‌ماند.

# درس ۳۴ — سلامت عملیاتی venue و کیفیت heartbeat

## پرسش
آیا venueهای ورودی از نظر heartbeat، شکاف sequence و پیام‌های ردشده سالم‌اند؟

## تابع
`analyze_venue_operational_health(observations, observed_at_ms=..., policy=...)`

## روش
برای هر venue سن، آخرین heartbeat، تعداد sequence gap و rejected message محاسبه/خوانده می‌شود. عبور از هر حد عملیاتی، venue را degraded می‌کند.

## کنترل کیفیت
حداقل تعداد venue، source ID، زمان heartbeat و دسترسی، یکتایی venue، عدم زمان آینده و تازگی داده اجباری است.

## تمایز از درس ۲۲
درس ۲۲ سازگاری قیمت و quote بین venueها را می‌سنجد؛ درس ۳۴ سلامت مسیر داده/heartbeat و توالی پیام‌ها را. سلامت عملیاتی، صحت قیمت را تضمین نمی‌کند.

## مرز
این درس صرفاً سلامت feed گزارش‌شده را ارزیابی می‌کند؛ دسترسی واقعی به matching engine یا امکان برداشت/معامله را ثابت نمی‌کند.

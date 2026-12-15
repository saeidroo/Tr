# آداپتور بازپخش آفلاین درس ۳۸ — Tardis book_snapshot_25

## وضعیت
ابزار فقط CSV یا CSV.GZ موجود روی دیسک را می‌خواند؛ هیچ API، اتصال زنده، WebSocket یا دانلود خودکار ندارد. تست‌های فعلی fixture مصنوعی‌اند و به معنی replay بازار واقعی نیستند. تا زمان دریافت آرشیو واقعی، ثبت checksum و بازپخش قابل تکرار، نمره درس ۳۸ تعیین نمی‌شود و Genesis در حالت score=null و verdict=UNKNOWN می‌ماند.

## تعریف دقیق عمق
شناسه سنجه: top25_min_side_quote_notional_within_50bps_v1

- mid برابر میانگین بهترین Ask و بهترین Bid است.
- عمق Ask مجموع price × amount حداکثر ۲۵ سطح Ask در فاصله حداکثر ۵۰ bps بالاتر از mid است.
- عمق Bid مجموع price × amount حداکثر ۲۵ سطح Bid در فاصله حداکثر ۵۰ bps پایین‌تر از mid است.
- عمق نهایی مقدار کوچک‌تر از دو سمت است؛ برای BTCUSDT واحد آن USDT است.
- این مقدار فقط عمق مشاهده‌شده در ۲۵ سطح است و نماینده کل دفتر سفارش نیست.

## زمان و صحت داده
timestamp و local_timestamp آرشیو Tardis به میکروثانیه UTC هستند و به میلی‌ثانیه تبدیل می‌شوند. timestamp زمان صرافی و local_timestamp زمان در دسترس‌شدن داده است. ترتیب ردیف‌های فایل (capture order بر پایهٔ local_timestamp) حفظ می‌شود؛ timestamp صرافی الزاماً در تمام ردیف‌ها صعودی نیست و adapter هرگز فایل را بر اساس آن مرتب نمی‌کند. هر رویداد فقط از snapshotهای قبلاً capture‌شده و در دسترس استفاده می‌کند. local time نباید قبل از exchange time باشد یا از سقف lag عبور کند. دفتر خالی، سطح ناقص، مقدار نامعتبر و دفتر crossed/locked رد می‌شوند.

## منطق استخراج رویداد
- baseline میانه پنجره snapshotهای قبل از شوک است.
- شوک وقتی ثبت می‌شود که عمق snapshot جاری حداقل shock_drop_pct درصد از baseline کمتر باشد.
- timestamp baseline متعلق به آخرین snapshot قبل از شوک است؛ مقدار baseline میانه پنجره قبلی است.
- post-shock فقط از snapshot واقع‌شده در افق ثابت target_post_shock_delay_ms و تلورانس تعیین‌شده انتخاب می‌شود.
- فقط داده‌ای مجاز است که local_timestamp آن از observed_at_ms عبور نکرده باشد. مهم‌تر اینکه برای baseline هر شوک، snapshotهای قبلی باید در زمان در دسترس‌شدن خود شوک نیز قبلاً دریافت شده باشند؛ داده‌ای که بعداً رسیده—even اگر timestamp صرافی قدیمی‌تری داشته باشد—وارد baseline آن شوک نمی‌شود.
- refractory period از شمارش چندباره شوک‌های نزدیک جلوگیری می‌کند.
- خروجی با قرارداد Lesson 38 سازگار است و صرفاً context ریسک نقدشوندگی است؛ رأی جهت‌دار یا سفارش تولید نمی‌کند.

## اجرا
python -m backend.learning.tardis_book_snapshot_replay ./BTCUSDT.csv.gz --exchange binance-futures --symbol BTCUSDT --instrument-id BTCUSDT --observed-at-ms 1700000020000 --output lesson38_replay.json

خروجی شامل SHA-256 آرشیو، تعداد snapshotها، تعداد رویدادها، تعریف سنجه و observations است. observations به تابع analyze_liquidity_resilience داده می‌شوند؛ policy باید depth_metric_id و افق ثابت یکسان داشته باشد.

## پذیرش
- تست fixture مصنوعی: parser، timestamp، evidence determinism، gzip، دفتر crossed، سطح ناقص، symbol mismatch، ترتیب زمانی و عدم نشت داده آینده.
- replay تاریخی واقعی: در انتظار آرشیو واقعی.
- نمره رسمی: تعیین نشده.


## آزمون خودکار کد
- GitHub Actions run `46896890936` (commit `55033e8afd454a87f48ebb67d5ac4ef80854ec2b`) روی commit کد `dd25b1ba2abfbf8b0754ca7635493dd1aa3aed50`: **658 passed, 24 skipped**.
- این نتیجه تست نرم‌افزاری parser، replay و اتصال قرارداد Lesson 38 را تأیید می‌کند؛ بازپخش واقعی بازار و ارزیابی خارج از نمونه همچنان انجام نشده است.


## ممیزی منشأ شواهد
برای هر رویداد، شناسهٔ شواهد ترکیبی از تمام snapshotهای baseline به‌علاوهٔ snapshot شوک و snapshot افق ثابت ساخته می‌شود. فهرست شناسه‌های baseline و ابتدا/انتهای پنجره نیز در خروجی ثبت می‌شوند؛ بنابراین مقدار میانهٔ baseline به چند ردیف انتخابی محدود و غیرقابل بازتولید نمی‌ماند.


## اجرای یکپارچه ارزیاب درس ۳۸
CLI علاوه بر استخراج observations، اکنون خود تابع `analyze_liquidity_resilience` را نیز اجرا می‌کند و نتیجهٔ واقعی Lesson 38 را در `lesson38_result` گزارش می‌دهد. پارامترهای policy قابل تنظیم:
- `--max-age-ms` (پیش‌فرض ۸۶۴۰۰۰۰۰)
- `--min-shocks` (پیش‌فرض ۳)
- `--min-recovery-ratio` (پیش‌فرض ۰٫۸)

حتی اگر ارزیاب به وضعیت available برسد، Lesson 38 صرفاً risk context است؛ CLI مقدار `genesis_score=null` و `verdict=UNKNOWN` را حفظ می‌کند. تست CLI نیز مسیر کامل parser → event extraction → Lesson 38 evaluator → گزارش Shadow-only را بررسی می‌کند.


آخرین تست یکپارچهٔ CLI پس از اصلاح assertion: **658 passed, 24 skipped**؛ GitHub Actions run `46896890936` با وضعیت success.


## اصلاح ممیزی ترتیب زمانی — نسخهٔ v2
مستندات رسمی Tardis می‌گویند ترتیب CSV همان ترتیب capture است و در timestampهای exchange هم‌میلی‌ثانیه‌ای باید ترتیب ردیف tie-break باشد. همچنین exchange timestamp ممکن است در دادهٔ واقعی یکنواخت صعودی نباشد. بنابراین الزام monotonic بودن timestamp صرافی در کل آرشیو اشتباه بود و باعث رد دادهٔ معتبر می‌شد.

در نسخهٔ v2:
- ترتیب capture با row_index حفظ و فقط تکرار/پس‌رفت row_index رد می‌شود.
- برای baseline، فقط ردیف‌های قبلی در ترتیب capture با exchange timestamp قبل از شوک و local arrival در دسترس تا زمان رسیدن شوک مجازند.
- snapshot مرجع قبل از شوک از نظر exchange timestamp انتخاب می‌شود؛ فاصلهٔ آن تا شوک باید داخل max_pre_shock_gap_ms باشد.
- post-shock فقط از ردیف‌های بعدی در ترتیب capture و با exchange timestamp پس از شوک در افق ثابت انتخاب می‌شود.
- تست regression برای exchange timestamp غیر monotonic اضافه شد؛ تست جداگانه، خرابی ترتیب capture را رد می‌کند.

این اصلاح هنوز جایگزین replay واقعی نیست؛ نتیجهٔ درس ۳۸ و نمره همچنان تا دریافت و بازپخش آرشیو واقعی نامشخص است.

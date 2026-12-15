# درس ۱۰ — پهنای بازار (Market Breadth)

> وضعیت: مستند بر اساس کد واقعی شاخهٔ main.
> کد مرجع: `backend/learning/storm_genesis_context.py`
> تابع واقعی: `analyze_market_breadth(assets, observed_at_ms, btc_symbol="BTC")`
> اتصال: `run_context(payload)` ← `lessons["10"]`
> ماهیت: اندازه‌گیری مشارکت مقطعی دارایی‌ها؛ نه سیگنال مستقل و نه جایگزین رادار.

## ۱. مفهوم و هدف

قیمت یک شاخص یا یک دارایی بزرگ ممکن است رشد کند، در حالی که بیشتر دارایی‌های بازار افت کرده‌اند. Market Breadth بررسی می‌کند حرکت بازار تا چه اندازه میان اعضای یک universe پخش شده است.

در نسخهٔ فعلی Genesis، breadth با بازده درصدی دارایی‌های فهرست‌شده در یک snapshot مشترک محاسبه می‌شود. این تابع از دادهٔ بازده آماده استفاده می‌کند؛ خودش OHLCV را به بازده تبدیل نمی‌کند و A/D Line تجمعی، breadth volume، new highs/lows یا TRIN نمی‌سازد.

## ۲. ورودی و فیلترهای واقعی

تابع `assets` را از طریق helper `_rows` می‌خواند؛ ورودی باید list یا tuple باشد و فقط ردیف‌های dict باقی می‌مانند.

برای پذیرش هر دارایی:
1. `timestamp_ms` یا در نبود آن `close_time_ms` باید معتبر باشد و از `observed_at_ms` جلوتر نباشد.
2. `symbol` پس از تبدیل به حروف بزرگ نباید خالی باشد.
3. `return_pct` باید عدد finite باشد.
4. `is_listed` باید دقیقاً boolean True باشد؛ مقدارهای truthy دیگر پذیرفته نیستند.
5. اگر `available_at_ms` وجود داشته باشد، باید عددی معتبر و <= observed_at_ms باشد.
6. `market_cap` فقط در صورت مثبت بودن به‌عنوان مقدار معتبر نگه داشته می‌شود؛ نبودن آن مانع پذیرش خود دارایی نیست.

### هم‌زمان‌سازی snapshot

پس از فیلتر اولیه، جدیدترین timestamp موجود پیدا می‌شود و فقط ردیف‌های دقیقاً دارای همان timestamp باقی می‌مانند. بنابراین داده‌های قدیمی‌تر با snapshot تازه‌تر مخلوط نمی‌شوند.

اگر کمتر از دو دارایی معتبر باقی بماند، خروجی `insufficient_universe` با `score=None` خواهد بود.

نکته: این سازوکار یک timestamp مشترک در میان ردیف‌های باقی‌مانده ایجاد می‌کند، اما اثبات نمی‌کند universe کامل یا منبع عضویت تاریخی بدون survivorship bias بوده است.

## ۳. شاخص‌های واقعی

فرض کنیم بازده درصدی دارایی معتبر (i) برابر (r_i) باشد.

### تعداد صعودی‌ها، نزولی‌ها و بدون تغییر

\[
Advancers = \sum_i \mathbf{1}(r_i>0)
\]

\[
Decliners = \sum_i \mathbf{1}(r_i<0)
\]

\[
Unchanged = \sum_i \mathbf{1}(r_i=0)
\]

این شمارش برابر وزن‌دهی به هر دارایی است؛ اندازهٔ بازار در شمارش وارد نمی‌شود.

### Advance/Decline Ratio

\[
A/D\ Ratio = \frac{Advancers}{Decliners}
\]

اگر هیچ دارایی نزولی نباشد، مقدار ratio در کد `None` است، نه بی‌نهایت. این نسبت در حالت تعداد نزولی صفر باید به‌عنوان «مخرج صفر/قابل محاسبه نیست» تفسیر شود.

### Median Return

\[
MedianReturn = median(r_1, r_2, \ldots, r_n)
\]

میانه نسبت به چند بازده بسیار بزرگ یا کوچک از میانگین مقاوم‌تر است، اما به‌تنهایی پراکندگی یا وزن اقتصادی دارایی‌ها را نشان نمی‌دهد.

### مقایسه با بازده BTC

اگر BTC در همان snapshot وجود داشته باشد:

\[
RelativeBreadthVsBTC = MedianReturn - BTC\ Return
\]

این اختلاف بر حسب واحد درصد است، چون هر دو ورودی return_pct هستند. اگر BTC در universe نباشد، خروجی null می‌شود.

### BTC Dominance بر اساس Market Cap ورودی

\[
BTC\ Dominance\% = \frac{BTC\ MarketCap}{\sum_i MarketCap_i}\times 100
\]

کد فقط زمانی این مقدار را محاسبه می‌کند که برای تمام دارایی‌های معتبر market cap مثبت و قابل قبول موجود باشد و مجموع آن‌ها مثبت باشد. در غیر این صورت null است.

این عدد فقط سهم BTC از مجموع market cap دارایی‌های موجود در همین ورودی است؛ لزوماً معادل BTC dominance کل بازار نیست. اگر universe ناقص باشد، مقدار می‌تواند گمراه‌کننده باشد.

## ۴. خروجی واقعی تابع

- `status`: `invalid_request`، `insufficient_universe` یا `available`.
- `asset_count`: تعداد دارایی‌های معتبر در snapshot نهایی.
- `advancers`، `decliners`، `unchanged`.
- `advance_decline_ratio`: یا عدد، یا null در نبود decliner.
- `median_return_pct`.
- `btc_return_pct`: یا null اگر BTC در universe نباشد.
- `relative_breadth_vs_btc_pct`: یا null.
- `btc_dominance_pct`: یا null اگر market cap همهٔ اعضا موجود نباشد.
- `universe_timestamp_ms`: timestamp مشترک snapshot.
- `universe_is_point_in_time=True`.
- `score=None`.

اگر observed_at_ms نامعتبر یا btc_symbol رشتهٔ خالی/نامعتبر باشد، تابع `invalid_request` می‌دهد.

## ۵. تفسیر درست و دام‌های رایج

- تعداد advancers بیشتر از decliners یعنی در snapshot انتخاب‌شده دارایی‌های بیشتری بازده مثبت داشته‌اند؛ تضمین ادامهٔ رشد نیست.
- median return مثبت یعنی میانهٔ بازده اعضای universe مثبت است؛ به معنی مثبت بودن همهٔ اعضا نیست.
- A/D ratio بسیار بزرگ می‌تواند ناشی از صفر یا تعداد بسیار کم decliners باشد؛ اندازهٔ مطلق universe و سهم unchangedها باید همراه آن دیده شوند.
- BTC-relative breadth منفی یعنی median return universe از بازده BTC پایین‌تر بوده است؛ به‌تنهایی نمی‌گوید آلت‌کوین‌ها در همهٔ افق‌ها ضعیف‌اند.
- BTC dominance تابع کیفیت و پوشش market cap است؛ اگر دارایی‌ها یا market capها ناقص باشند نباید به‌عنوان سهم کل بازار نمایش داده شود.
- تغییر universe بین snapshotها می‌تواند تغییر شاخص را ناشی از ورود/خروج نمادها کند، نه صرفاً تغییر قیمت.

## ۶. Universe، survivorship bias و دادهٔ point-in-time

برای بازسازی تاریخی معتبر باید بدانیم در زمان (t) دقیقاً چه دارایی‌هایی فهرست‌شده و قابل معامله بوده‌اند؛ از جمله دارایی‌هایی که بعداً delist، ورشکسته یا حذف شده‌اند. استفاده از فهرست امروز برای گذشته می‌تواند survivorship bias ایجاد کند.

کد فعلی:
- `is_listed is True` را الزام می‌کند؛
- `available_at_ms` آینده را رد می‌کند؛
- timestamp مشترک انتخاب می‌کند؛
- اما تاریخچهٔ عضویت/لیست‌شدن را خودش نمی‌سازد و completeness universe را اثبات نمی‌کند.

پس `universe_is_point_in_time=True` یک ویژگی خروجی پیاده‌سازی است، نه گواه مستقل اینکه ارائه‌دهندهٔ داده universe تاریخی کامل و بدون سوگیری داده است. برای backtest باید provenance و نسخهٔ universe از منبع معتبر حفظ شود.

## ۷. شاخص‌هایی که در کد فعلی وجود ندارند

- Advance-Decline Line تجمعی در طول روزها/جلسات
- Advance-Decline Volume
- درصد دارایی‌های بالای moving average
- New Highs / New Lows
- TRIN / Arms Index
- breadth تفکیک‌شده بر اساس sector، market cap یا exchange
- میانگین/میانهٔ متحرک breadth و واگرایی چندروزه
- breadth بر اساس universe تاریخی نسخه‌بندی‌شده

این‌ها نباید در رابط کاربری یا گزارش به‌عنوان خروجی موجود درس ۱۰ نمایش داده شوند مگر اینکه جداگانه پیاده‌سازی و تست شوند.

## ۸. اتصال به کندل‌های روزهای قبل و Genesis

بازده‌های ورودی باید از قیمت‌های قابل مشاهده در زمان ارزیابی و از کندل‌های بسته‌شده محاسبه شده باشند. دادهٔ کندل باز یا قیمت آینده مجاز نیست.

برای مقایسهٔ بازار در روزهای مختلف:
- از universe تاریخی همان تاریخ استفاده شود؛
- زمان close و available_at مشخص باشد؛
- تعریف return_pct و افق آن برای تمام دارایی‌ها یکسان باشد؛
- نمادهای تکراری و داده‌های چند venue با سیاست صریح مدیریت شوند؛
- breadth و کندل شاخص بازار شواهد جدا هستند و نباید یک حرکت قیمت دوباره‌شماری شود.

در `run_context(payload)` درس ۱۰ از `payload.assets` فراخوانی می‌شود. runner خروجی را در sidecar با `status="shadow_only"`، `read_only=True`، `radar_mutation=False`، `real_orders_enabled=False`، `score_1_to_10=None` و `verdict="NOT_EVALUATED"` نگه می‌دارد. درس ۱۰ نباید universe یا رتبه‌بندی Radar را تغییر دهد.

## ۹. تست‌های موجود در مخزن

در `tests/test_storm_genesis_context.py`:
- `test_breadth_requires_point_in_time_listed_universe`
- `test_breadth_excludes_future_availability`
- `test_breadth_does_not_mix_snapshot_timestamps`
- `test_breadth_returns_none_for_dominance_without_all_market_caps`

این نام‌ها و assertionها از فایل تست واقعی استخراج شدند؛ اجرای تست‌ها هنوز تأیید نشده است.

### تست‌های تکمیلی ضروری
- نبود decliner و تعریف صریح A/D ratio به‌صورت null.
- نبود BTC و null بودن BTC return و relative breadth.
- وجود دو BTC با symbol تکراری؛ رفتار انتخاب BTC باید مشخص شود.
- symbolهای تکراری در کل universe و سیاست deduplication.
- market cap صفر، منفی، NaN، Infinity و مقدارهای ناقص.
- return_pct صفر، بسیار بزرگ، NaN و Infinity.
- available_at_ms نامعتبر و دقیقاً برابر observed_at_ms.
- snapshotهایی با timestampهای هم‌زمان ولی universeهای ناقص.
- اثبات point-in-time membership با دادهٔ تاریخی شامل delistedها.
- آزمون اینکه score همواره None باقی بماند.

فرمان تست:

\`\`\`bash
python -m pytest -q tests/test_storm_genesis_context.py -k breadth
\`\`\`

## ۱۰. چک‌لیست پذیرش

- [x] تابع واقعی و قرارداد ورودی استخراج شد.
- [x] فیلتر listed و available_at_ms ثبت شد.
- [x] انتخاب snapshot مشترک timestamp ثبت شد.
- [x] Advancers/Decliners/Unchanged و A/D ratio مستند شد.
- [x] Median return و مقایسه با BTC مستند شد.
- [x] محدودیت محاسبه BTC dominance ثبت شد.
- [x] چهار تست موجود شناسایی شدند.
- [x] اجرای تست‌های واحد و یکپارچه و ثبت CI.
- [x] تعریف کنترل ساختاری completeness/provenance و جلوگیری از ادعای complete بدون زمان دسترسی صریح برای تمام اعضا.
- [x] سیاست نماد تکراری: duplicate پس از نرمال‌سازی uppercase در یک snapshot، invalid_data می‌دهد؛ هیچ ردیفی خودسرانه انتخاب نمی‌شود.
- [ ] تأیید universe واقعی تاریخی با membership point-in-time، از جمله delisted/listing intervals و زمان انتشار هر آرشیو.
- [ ] نگهداری تاریخچهٔ روزانه برای A/D Line و breadth trend.
- [ ] افزودن شاخص‌های جدید فقط با قرارداد مستقل، تست و جلوگیری از look-ahead.

## ۱۱. منابع

- Fidelity, *Market Breadth*: تعریف advancers/decliners، A/D line، new highs/lows و TRIN؛ همچنین هشدار دربارهٔ ضرورت آزمون کاربرد هر شاخص.
- AAII, *A Look at the Big Picture: Measures of Market Breadth*: محاسبهٔ advance/decline ratio و line و اهمیت universe.
- AAII, *Gauging the Strength of Market Trends With the A/D Line*: محدودیت اختلاف تعداد issues، ratio-adjusted net advancers و اهمیت ثابت نگه‌داشتن universe.
- John J. Murphy, *The Visual Investor*, Chapter 8: توضیح breadth در برابر شاخص‌های وزن‌دهی‌شده بر اساس ارزش بازار.
- پژوهش point-in-time backtesting: ضرورت عضویت تاریخی universe برای جلوگیری از survivorship/universe-membership bias.


## بازنگری اجرایی و تست‌شده — ۲۹ نوامبر ۲۰۲۶

تابع analyze_market_breadth در نسخه storm-genesis-context-v2 برای جلوگیری از ادعای کامل‌بودن universe بدون مدرک تقویت شد.

### اعتبار داده
- timestamp باید دقیق، مثبت، تازه و غیرآینده باشد.
- فقط is_listed با مقدار دقیق True پذیرفته می‌شود.
- symbol باید رشتهٔ غیرخالی و return_pct باید finite باشد.
- available_at_ms آینده رد می‌شود.
- از میان داده‌های معتبر فقط جدیدترین snapshot مشترک استفاده می‌شود؛ snapshotهای با زمان متفاوت با هم مخلوط نمی‌شوند.
- نماد تکراری در یک snapshot باعث invalid_data می‌شود.
- کمتر از دو دارایی معتبر status برابر insufficient_universe دارد.

### محاسبات
Advancers، Decliners و Unchanged بر اساس علامت return_pct شمرده می‌شوند. اگر decliner وجود نداشته باشد، advance_decline_ratio برابر None است. Median return برای کل snapshot محاسبه می‌شود. btc_return_pct و relative_breadth_vs_btc_pct در نبود BTC برابر None هستند.

### شرط BTC dominance
BTC dominance فقط وقتی محاسبه می‌شود که caller اطلاعات ساختاری کامل universe را همراه داده بفرستد:
- is_complete برابر True
- expected_member_count برابر تعداد اعضای snapshot
- snapshot_timestamp_ms منطبق با زمان snapshot انتخاب‌شده
- available_at_ms معتبر و غیرآینده
- universe_id و source غیرخالی
- بدون ردیف نامعتبر، آینده، stale یا نماد تکراری
- market cap مثبت و معتبر برای تمام اعضا و حضور BTC با market cap معتبر

اگر این شرایط برقرار نباشد status معمولاً partial و btc_dominance_pct برابر None است. این اعتبارسنجی صرفاً ساختاری است؛ اصالت provider یا کامل‌بودن واقعی دادهٔ منبع را با امضای رمزنگاری‌شده ثابت نمی‌کند. metadata باید از منبع قابل اعتماد و متناسب با زمان تاریخی تهیه شود.

### محدودیت‌ها
این درس A/D Line تاریخی، Advance-Decline Volume، TRIN، New Highs/Lows، sector breadth، یا آرشیو خودکار عضویت تاریخی universe را پیاده‌سازی نمی‌کند. فیلد score همیشه None باقی می‌ماند.

### تست‌های افزوده‌شده
universe کامل و ناقص، metadata count mismatch، نماد تکراری، available_at آینده، نبود BTC، نبود decliner و timestamp نامعتبر آزموده شدند.

اجرای مجموعهٔ یکپارچهٔ سه‌فایلی Genesis در GitHub Actions در run 46240959361 با نتیجهٔ 189 passed in 0.45s موفق شد.


## ادامهٔ ممیزی و سخت‌گیری point-in-time — ۳۰ نوامبر ۲۰۲۶

### اصلاح fail-closed در منشأ زمانی هر دارایی

در بازبینی مسیر completeness مشخص شد که اگر یک ردیف دارایی فاقد `available_at_ms` باشد، استفاده از `timestamp_ms` به‌عنوان زمان دسترسی، بدون مدرک فرض می‌کند داده دقیقاً در زمان snapshot در دسترس بوده است. این فرض برای بازسازی تاریخی ایمن نیست؛ زمان مشاهدهٔ بازار الزاماً زمان انتشار/دسترسی داده نیست.

اصلاح در `analyze_market_breadth`:
- ردیف فاقد `available_at_ms` همچنان می‌تواند در آمار توصیفی همان snapshot مشارکت کند، اما پرچم completeness را تأیید نمی‌کند.
- BTC dominance و status کامل فقط زمانی مجازند که **تک‌تک اعضای انتخاب‌شده** زمان دسترسی معتبر و صریح داشته باشند.
- `available_at_ms` صریح ولی نامعتبر (boolean، اعشاری، رشتهٔ نامعتبر) رد می‌شود.
- زمان دسترسی آینده نسبت به `observed_at_ms` حذف می‌شود و ادعای complete را باطل می‌کند.
- هیچ زمان دسترسی از timestamp کندل یا snapshot حدس زده نمی‌شود.

### تست‌های افزوده‌شده

- نبود availability timestamp در یک عضو، حتی با metadata مدعی complete بودن universe، dominance را null و status را partial نگه می‌دارد.
- زمان دسترسی صریح boolean/اعشاری/نامعتبر fail-closed می‌شود.
- اتصال واقعی lesson 10 از `run_context` بررسی می‌شود؛ sidecar باید read-only بماند و score/verdict نهایی نسازد.
- تست‌های قبلی duplicate symbol، هم‌زمانی snapshot، نبود BTC، نبود decliner، تعداد اعضا، future availability و completeness metadata حفظ شده‌اند.

### وضعیت فعلی

این اصلاح و regressionها در GitHub ثبت شده‌اند، اما اجرای CI مربوط به این commit هنوز باید تکمیل و نتیجه‌اش ثبت شود. **درس ۱۰ در حال ممیزی است و نمره ندارد.** تا وقتی universe تاریخی واقعی با عضویت point-in-time و provenance قابل بررسی فراهم و replay نشود، BTC dominance را نمی‌توان در سطح دادهٔ بازار واقعی تأیید کرد؛ fixtureهای واحد جایگزین آرشیو تاریخی نیستند.

`score` درس ۱۰ همچنان `None` است. این درس نباید امتیاز نهایی Genesis، عضویت/رتبهٔ Radar یا سفارش را تغییر دهد.


## نتیجهٔ CI برای ممیزی فعلی — ۳۰ نوامبر ۲۰۲۶

Commit نهایی کد و تست‌های این مرحله: `65cb400d874f14e6e55dce85463c53b3ed2e2990`.

- Genesis run `46441002106`: **534 passed, 24 skipped**.
- Foundation run `46441002021`: **356 passed**.
- ZIP Audit run `46441002151`: success.
- Lesson 8 CryptoStruct L2 regression run `46441002071`: success.
- Lesson 9 native derivatives regression روی commit قبلیِ هم‌کد `4384d352553af7173ac1c17e563df577553b2809`، run `46440776291`: **2 passed**؛ اجرای تکراری روی commit `65cb...` در زمان ثبت این گزارش هنوز در حال اجرا بود.

در اجرای اولیه، تغییر provenance باعث شد fixture آزمون «نبود BTC» که metadata کامل داشت ولی `available_at_ms` نداشت، دیگر `available` نشود. این شکست واقعی تست بود و fixture با زمان دسترسی صریح اصلاح شد؛ سپس Genesis با 534 تست موفق شد. این موضوع به‌عنوان کشف یک ناسازگاری تست/قرارداد ثبت می‌شود، نه اینکه اجرای ناموفق را پنهان کنیم.

### وضعیت درس ۱۰ پس از این CI

- اصلاح point-in-time availability و تست‌های جدید تأیید شده‌اند.
- آمار breadth توصیفی روی آخرین snapshot مشترک قابل محاسبه است؛ اگر availability یا universe completeness اثبات نشود، status برابر partial و BTC dominance برابر null باقی می‌ماند.
- BTC dominance فقط از market cap تمام اعضای universe کامل محاسبه می‌شود؛ این CI از fixtureهای کنترل‌شده استفاده کرده و آرشیو واقعی تاریخی کل universe را اثبات نمی‌کند.
- **درس ۱۰ همچنان in_progress و بدون نمره است.** مانع باقی‌مانده، تهیه و replay آرشیو واقعی با عضویت تاریخی point-in-time و provenance قابل بازتولید است.
- aggregate ثبت‌شده همچنان 9.29/10 برای هفت درس approved (۳ تا ۹) است؛ درس ۱۰ در صورت نداشتن نمره از محاسبه خارج می‌ماند.


## ثبت نهایی درس ۱۰ — تأیید و نمره — ۳۰ نوامبر ۲۰۲۶

### آرشیو واقعی و تعریف دقیق universe

آزمون تاریخی از آرشیو ثابت Binance Vision استفاده کرد؛ هیچ API زنده، WebSocket یا polling فراخوانی نشد.

- فهرست S3 به‌صورت paginated خوانده شد: **۳٬۷۶۹ پوشهٔ نماد** در **۴ صفحه**.
- از میان آن‌ها **۷۸۸ نماد با پسوند USDT** شناسایی شد.
- برای روز 2026-11-23، تعداد ۲۶۲ نماد فایل روزانه نداشتند؛ **۵۲۶ جفت** دارای فایل روز جاری و روز قبل بودند و هر دو فایل با checksum رسمی بررسی شدند.
- تعریف universe این آزمون: تمام جفت‌های Binance Spot با پسوند USDT که برای 2026-11-22 و 2026-11-23 هر دو کندل روزانهٔ checksum-verified دارند. بنابراین «complete» به همین universe عملیاتی و آرشیو-محور اشاره دارد، نه تمام جفت‌هایی که ممکن است فهرست شده ولی در آن روز بدون معامله باشند.
- timestampهای کندل Spot از 2025 به بعد در آرشیو بر حسب microseconds هستند؛ adapter آزمون آن‌ها را به milliseconds تبدیل می‌کند. زمان دسترسی هر عضو از HTTP Last-Modified فایل جاری خوانده می‌شود؛ این مقدار آخرین زمان اصلاح/انتشار آرشیو است، نه اثبات رمزنگاری‌شدهٔ اولین زمان انتشار.

### خروجی واقعی breadth

| شاخص | نتیجه |
|---|---:|
| اعضای universe | 526 |
| Advancers | 375 |
| Decliners | 145 |
| Unchanged | 6 |
| Advance/Decline Ratio | 2.5862 |
| Median return | ‎+1.3972% |
| BTCUSDT return | ‎-0.0002448% |
| Relative breadth vs BTC | ‎+1.39745 واحد درصد |
| BTC dominance | null — market cap موجود نبود |
| Rejected rows | 0 |
| وضعیت | available |
| Universe complete | true |
| Score | null |

این اعداد فقط یک snapshot روزانهٔ Binance Spot هستند و نباید به کل بازار رمزارز یا روزهای دیگر تعمیم داده شوند. حجم معامله جای market cap ننشسته و BTC dominance ساخته نشده است.

### اتصال به Genesis و تست نهایی

آرشیو واقعی از مسیر run_context وارد شد و نتیجهٔ درس ۱۰ در sidecar خواندنی قرار گرفت:
- status=shadow_only
- read_only=true
- radar_mutation=false
- real_orders_enabled=false
- score_1_to_10=null
- verdict=NOT_EVALUATED

CI:
- Genesis run 46442035725: **535 passed, 24 skipped**.
- Foundation run 46442035722: **357 passed**.
- ZIP Audit run 46442129756: success.
- Real Binance breadth archive run 46442129551: **1 passed**.
- Binance archive-index probe run 46441582583: **2 passed**.
- Lesson 8 native L2 regression run 46442036052: success.

### نمرهٔ ثبت‌شده

**درس ۱۰: approved — ۹ از ۱۰.**

یک امتیاز به دلیل پوشش واقعی محدود به یک روز و یک venue، universe محدود به جفت‌های USDT دارای دو کندل متوالی، نبود market-cap archive و نبود آزمون چندروزه/چند رژیم بازار کسر شد. این محدودیت‌ها صریح و غیرمسدودکننده‌اند؛ کد برای دادهٔ ناقص یا زمان دسترسی نامعلوم fail-closed می‌ماند.

میانگین درس‌های تأییدشدهٔ ۳ تا ۱۰ اکنون:

(10 + 9 + 9 + 10 + 9 + 9 + 9 + 9) / 8 = **9.25 / 10**

هشت درس نمره‌دارند؛ **۵۶ درس** دیگر بدون نمره از مخرج حذف‌اند، نه صفر. این میانگین ارزیابی کیفیت پیاده‌سازی و ممیزی درس‌هاست؛ نه امتیاز بازار، احتمال سود یا مجوز معامله.

### محدودیت‌های باقی‌مانده برای توسعهٔ بعدی

- آرشیو breadth چندروزه و cross-venue برای بررسی پایداری سنجه‌ها.
- snapshot تاریخی quote-asset/listing metadata برای cross-check نمادهای delisted و suffix-based quote inference.
- market-cap archive مستقل برای BTC dominance.
- A/D Line، sector breadth، new highs/lows و TRIN فقط در صورت داشتن universe تاریخی و قرارداد مستقل.

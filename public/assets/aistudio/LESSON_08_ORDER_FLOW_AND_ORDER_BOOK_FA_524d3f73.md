# درس ۸ — جریان سفارش و دفتر سفارش (Order Flow & Order Book)

> وضعیت: مستند بر اساس کد واقعی شاخهٔ main.
> کد مرجع: `backend/learning/storm_genesis_context.py`
> تابع واقعی: `analyze_order_flow(trades, orderbook, observed_at_ms, max_age_ms=5000)`
> اتصال: `run_context(payload)` ← `lessons["8"]`
> ماهیت: شواهد ریزساختار بازار؛ نه سیگنال مستقل و نه مشاهدهٔ سفارش‌های پنهان.

## ۱. هدف درس

تفکیک دو منبع داده که نباید با هم اشتباه شوند:
1. معاملات اجراشده (Trades): چه مقدار معامله با سمت آغازگر خرید یا فروش ثبت شده است؟
2. دفتر سفارش (Limit Order Book): در بهترین قیمت خرید و فروش چه حجمی در صف قرار دارد؟

معاملهٔ اجراشده، سفارش limit ثبت‌شده و تغییر/لغو سفارش سه رویداد متفاوت‌اند. پیاده‌سازی فعلی Genesis فقط معاملات دارای aggressor side صریح و یک snapshot دفتر سفارش را می‌خواند؛ محاسبهٔ کامل Order Flow Imbalance رویدادمحور (OFI) انجام نمی‌دهد.

## ۲. ورودی‌های واقعی

### ۲.۱. معاملات

هر معاملهٔ قابل قبول باید:
- زمان معتبر داشته باشد و از `observed_at_ms` جلوتر نباشد؛
- `price` و `quantity` مثبت و قابل تبدیل عددی باشند؛
- `aggressor_side` پس از lowercase دقیقاً `buy` یا `sell` باشد.

سمت آغازگر از فیلد صریح منبع داده گرفته می‌شود. تابع از رنگ کندل، تغییر قیمت یا جهت معاملهٔ قبلی سمت خریدار/فروشنده را حدس نمی‌زند. رکورد بدون aggressor side حذف می‌شود.

### ۲.۲. دفتر سفارش

`orderbook` باید یک dictionary با:
- `timestamp_ms` معتبر؛
- آرایهٔ غیرخالی `bids` و `asks`؛
- هر دو سمت آرایهٔ غیرخالی از levelهای دارای قیمت و مقدار مثبت داشته باشند؛
- قیمت‌های تکراری در هر سمت نداشته باشند؛
- بهترین bid پس از مرتب‌سازی کوچک‌تر از بهترین ask باشد؛
- سن snapshot حداکثر `max_age_ms` (پیش‌فرض ۵۰۰۰ میلی‌ثانیه) باشد.

همهٔ levelها اعتبارسنجی و بر اساس قیمت مرتب می‌شوند. بهترین bid/ask برای spread و top-level imbalance استفاده می‌شود. برای imbalance عمق، تعداد یکسانی از levelهای برتر دو سمت (N=min(bid_levels, ask_levels)) مقایسه می‌شود تا snapshot با تعداد level نامساوی به‌طور مصنوعی یک‌طرفه نشود.

## ۳. محاسبات واقعی معاملات

ارزش اسمی هر معامله:

\[
Notional_i = Price_i \times Quantity_i
\]

سپس:

\[
BuyNotional = \sum_{i: side_i=buy} Notional_i
\]

\[
SellNotional = \sum_{i: side_i=sell} Notional_i
\]

و دلتا:

\[
DeltaNotional = BuyNotional - SellNotional
\]

- دلتا مثبت: ارزش معاملات با aggressor خرید در نمونهٔ ورودی بیشتر است.
- دلتا منفی: ارزش معاملات با aggressor فروش بیشتر است.
- دلتا صفر: دو ارزش اسمی برابرند.

**تفسیر محدود:** دلتا فقط جریان معاملات پذیرفته‌شده در ورودی است. این مقدار به‌تنهایی فشار پایدار، جهت آینده، ورود پول خالص یا احتمال رشد قیمت را ثابت نمی‌کند. برای مقایسهٔ دو بازار یا دو بازه باید ارز مظنه، قرارداد، اندازهٔ قرارداد، بازهٔ زمانی و پوشش feed یکسان/قابل تبدیل باشد.

## ۴. محاسبات واقعی دفتر سفارش

با بهترین bid قیمت (P_b)، مقدار (Q_b)، بهترین ask قیمت (P_a) و مقدار (Q_a):

### عدم‌توازن عمق با تعداد level برابر

با N=min(number_of_bids, number_of_asks)، فقط N سطح برتر هر سمت مقایسه می‌شود:

\[
Q_b^{(N)}=\sum_{i=1}^{N}q_{bid,i}, \qquad Q_a^{(N)}=\sum_{i=1}^{N}q_{ask,i}
\]

\[
Imbalance_N=\frac{Q_b^{(N)}-Q_a^{(N)}}{Q_b^{(N)}+Q_a^{(N)}}
\]

دامنهٔ نظری از -۱ تا +۱ است. مقدار مثبت یعنی عمق تجمیعی N سطح bid بیشتر است؛ مقدار منفی یعنی عمق N سطح ask بیشتر است. این مقایسه همچنان به تعداد level و فاصلهٔ قیمت آن‌ها وابسته است و عمق کل بازار را ثابت نمی‌کند.

فیلد جداگانهٔ top_level_imbalance فقط بهترین level هر سمت را مقایسه می‌کند. فیلدهای bid_available_depth_quantity و ask_available_depth_quantity مجموع همهٔ levelهای دریافت‌شده را گزارش می‌کنند، اما در محاسبهٔ imbalance به کار نمی‌روند.

### اسپرد بر حسب basis point

\[
Mid = \frac{P_a+P_b}{2}
\]

\[
Spread_{bps}=\frac{P_a-P_b}{Mid}\times 10000
\]

اسپرد کوچک‌تر معمولاً نشان‌دهندهٔ هزینهٔ عبور کمتر در همان snapshot است، اما لغزش اجرای سفارش، کارمزد، عمق چندسطحی و سرعت تغییر دفتر را اندازه نمی‌گیرد.

## ۵. شماره توالی (Sequence Gap)

اگر رکوردهای پذیرفته‌شدهٔ معامله دارای `sequence` عددی باشند، کد مقادیر یکتا را مرتب می‌کند و تعداد عددهای صحیحِ بین sequenceهای متوالی را جمع می‌زند:
`gap_count = sum(max(0, current - previous - 1))`.

مثلاً توالی ۱۰ و ۱۵ مقدار ۴ می‌دهد؛ یعنی چهار مقدار میانیِ sequence در رکوردهای پذیرفته‌شده دیده نشده‌اند. این عدد **تعداد قطعی پیام‌های ازدست‌رفته نیست**:
- فقط زمانی قابل تفسیر است که sequence در منبع پیوسته و در همان stream/scope باشد.
- اگر feed شناسه‌ها را بین چند کانال، نماد یا اتصال مجدد مشترک کند، پرش طبیعی ممکن است رخ دهد.
- gapهای ابتدا و انتهای بازه از دادهٔ محدود حاضر قابل استنتاج نیستند.
- sequenceهای رکوردهایی که به‌علت trade ID متعارض حذف شده‌اند، دیگر در محاسبه وارد نمی‌شوند.
- شناسه‌های تکراری sequence در محاسبهٔ فعلی به یک مقدار یکتا فروکاسته می‌شوند.

## ۶. تازگی داده و محدودیت زمانی مهم

هم snapshot دفتر سفارش و هم تک‌تک معاملات با همان `max_age_ms` کنترل می‌شوند؛ دادهٔ قدیمی‌تر از حد مجاز پذیرفته نمی‌شود. در این نسخه پنجرهٔ مستقل برای trades وجود ندارد.

**محدودیت مهم کشف‌شده:** برخلاف دفتر سفارش، معاملات قدیمی می‌توانند در صورت داشتن timestamp معتبر و نگذشتن از observed_at_ms همچنان وارد جمع شوند. بنابراین مصرف‌کننده باید پیش از ارسال، بازهٔ معاملات را خودش محدود کند یا کد با پارامتر trade window مستقل اصلاح شود. این موضوع در دفتر وضعیت به‌عنوان کار اصلاحی ثبت می‌شود.

## ۷. خروجی واقعی تابع

- `status`: `invalid_request`، `available`، `partial` یا `insufficient_data`. اگر حداقل یک منبع قابل استفاده باشد ولی ردیف نامعتبر یا دفتر سفارش ارسالی نامعتبر باشد، وضعیت `partial` است.
- `trade_count`: تعداد معاملات پذیرفته‌شده.
- `buy_notional`، `sell_notional`، `delta_notional`: فقط وقتی حداقل یک معامله معتبر وجود دارد؛ وگرنه null.
- `book.status`: `available` یا `unavailable`.
- `book.imbalance`: عمق N سطح برابر در دو سمت؛ `book.top_level_imbalance`: بهترین level؛ `book.spread_bps`: spread بهترین bid/ask.
- `sequence_gap_count`: تعداد فاصله‌های sequence، اگر sequence موجود باشد.
- `aggressor_side_source="explicit_input_only"`.
- `absorption_is_hypothesis_not_fact=True`.
- `score=None`.

وضعیت available یعنی حداقل یک معامله معتبر یا دفتر سفارش قابل قبول وجود دارد؛ تضمین نمی‌کند هر دو منبع در دسترس باشند.

## ۸. مفاهیم علمی که در نسخهٔ فعلی پیاده‌سازی نشده‌اند

### Trade imbalance در برابر OFI

Trade imbalance از خرید/فروش اجراشده ساخته می‌شود. OFI پژوهش Cont, Kukanov & Stoikov تغییرات عرضه و تقاضا در بهترین bid/ask را با رویدادهای ورود سفارش limit، اجرای market order و لغو سفارش ترکیب می‌کند. بنابراین دلتا معاملات فعلی Genesis را نباید OFI نامید.

### جذب سفارش (Absorption)

جذب، فرضیه‌ای دربارهٔ جذب فشار تهاجمی توسط نقدینگی سمت مقابل است. برای ارزیابی آن معمولاً به جریان معاملات زمان‌دار، تغییرات متوالی عمق، واکنش قیمت، لغو/افزودن سفارش و زمینهٔ زمانی نیاز است. کد فعلی فقط تصریح می‌کند `absorption_is_hypothesis_not_fact=True`؛ جذب را محاسبه یا اثبات نمی‌کند.

### Spoofing و دیوار جعلی

یک snapshot یا صف بزرگ به‌تنهایی spoofing را ثابت نمی‌کند. برای بررسی معتبر باید عمر سفارش، تغییرات و لغوها، شناسه/رفتار سفارش در حد مجاز داده، و قواعد بازار بررسی شوند. هیچ‌یک در تابع فعلی پیاده نشده است.

## ۹. اتصال به کندل‌های روزهای قبل و Genesis

- کندل‌های روز قبل می‌توانند زمینهٔ قیمت و ساختار را بدهند؛ اما aggressor side باید از feed معاملات بیاید، نه از رنگ کندل.
- دلتا معاملات و imbalance دفتر سفارش دو feature هم‌معنا نیستند؛ با یکدیگر یا با حجم کندل دوباره‌شماری نشوند.
- برای هر snapshot و trade باید timestamp، نماد، بازار، واحد quantity و منبع feed حفظ شود.
- اگر دادهٔ لحظه‌ای موجود نیست، خروجی این درس ناموجود می‌ماند؛ از OHLCV برای ساختن دفتر سفارش مصنوعی استفاده نمی‌کنیم.

`run_context(payload)` این تابع را با `payload.trades` و `payload.orderbook` فراخوانی می‌کند. runner خروجی را در sidecar با `status="shadow_only"`، `read_only=True`، `radar_mutation=False`، `real_orders_enabled=False`، `score_1_to_10=None` و `verdict="NOT_EVALUATED"` نگه می‌دارد. درس ۸ اجازهٔ تغییر فهرست یا رتبهٔ رادار را ندارد.

## ۱۰. تست‌های موجود در مخزن

در `tests/test_storm_genesis_context.py`:
- `test_order_flow_uses_explicit_aggressor_side`
- `test_order_flow_does_not_infer_side_from_missing_field`
- `test_order_flow_accepts_array_orderbook_levels`
- `test_order_flow_rejects_stale_orderbook`
- `test_order_flow_rejects_future_trade`

تست‌های موجود و جدید در `tests/test_storm_genesis_context.py` اجرا شدند. در CI نهایی، workflow Genesis روی commit کد/تست `ef90953751b0383c6dd643d6764139e3f8fd4d4e` با 459 passed و 24 skipped موفق شد؛ تست‌های skip شده به آرشیوهای خارج از workflow واحد وابسته‌اند. Foundation workflow نیز بعداً روی همان commit با نتیجهٔ 283 passed تکمیل شد؛ این اجرای Foundation صحت آرشیوهای OHLCV و regression suite عمومی را تأیید می‌کند، نه وجود یا صحت آرشیو تاریخی L2 برای درس ۸.

### تست‌های تکمیلی ضروری
- رد aggressor side ناشناخته، quantity/price صفر، منفی، NaN و infinity.
- محاسبهٔ دقیق imbalance و spread و رد bid >= ask.
- مرز سن orderbook دقیقاً برابر max_age و یک میلی‌ثانیه بیشتر.
- رد timestamp آینده و timestamp نامعتبر برای snapshot.
- سن‌سنجی مستقل معاملات؛ دادهٔ خیلی قدیمی نباید در delta جاری جمع شود.
- چند معامله با واحد/نماد متفاوت؛ نباید بدون تبدیل در یک notional جمع شوند.
- sequenceهای ۱،۲،۵،۶؛ مستندسازی اینکه خروجی دو gap event نیست بلکه یک فاصلهٔ غیرمتوالی است.
- sequence تکراری، منفی، اعشاری و streamهای مختلف.
- book معتبر بدون trade و trade معتبر بدون book.
- تضمین `score is None` و عدم تولید verdict یا دستور معامله.

فرمان تست:

\`\`\`bash
python -m pytest -q tests/test_storm_genesis_context.py -k order_flow
\`\`\`

## ۱۱. چک‌لیست پذیرش

- [x] تابع واقعی و قرارداد ورودی از سورس استخراج شد.
- [x] فرمول buy/sell notional و delta ثبت شد.
- [x] فرمول best-level imbalance و spread ثبت شد.
- [x] محدودیت snapshot تک‌سطحی مشخص شد.
- [x] trade imbalance از OFI تفکیک شد.
- [x] جذب و spoofing به‌عنوان قابلیت پیاده‌نشده مشخص شدند.
- [x] تست‌های موجود شناسایی شدند.
- [x] اجرای تست‌های رگرسیون و ثبت نتیجهٔ CI.
- [x] کنترل age برای معاملات و snapshot با `max_age_ms` مشترک.
- [x] مقایسهٔ عمق در تعداد level برابر و گزارش عمق موجود هر سمت.
- [x] جلوگیری از مسموم‌شدن dedup با sequence نامعتبر و رد sequence منفی.
- [x] ثبت ردیف غیر-dict به‌عنوان invalid و partial کردن وضعیت در صورت وجود book ارسالی نامعتبر.
- [ ] حفظ و تطبیق اجباری venue، quote currency، quantity unit و contract multiplier در قرارداد داده.
- [ ] OFI رویدادمحور فقط با دادهٔ رویدادهای LOB و تست مستقل اضافه شود؛ از delta فعلی به‌عنوان جایگزین استفاده نشود.

## ۱۲. منابع پژوهشی

- Cont, Kukanov & Stoikov (2014), *The Price Impact of Order Book Events*, Journal of Financial Econometrics 12(1), 47–88. مقاله نشان می‌دهد OFI رویدادمحور با تغییرات کوتاه‌مدت قیمت ارتباط دارد و ضریب اثر آن با عمق بازار رابطهٔ معکوس دارد.
- Oxford Academic, صفحهٔ مقاله و مشخصات انتشار.
- Sasha Stoikov, توضیح پژوهش و یافته‌های مربوط به سفارش‌های limit، market و cancellation.


## بازنگری اجرایی و تست‌شده — ۲۹ نوامبر ۲۰۲۶

تابع analyze_order_flow در نسخه storm-genesis-context-v2 قرارداد جریان معاملات و دفتر سفارش را تقویت کرد.

### معاملات
- timestamp هر معامله باید صحیح، مثبت، غیرآینده و حداکثر به اندازهٔ max_age_ms قدیمی باشد.
- price و quantity باید مثبت و finite باشند.
- aggressor_side باید صریحاً buy یا sell باشد. جهت معامله از رنگ کندل یا حرکت قیمت حدس زده نمی‌شود.
- در صورت ارسال expected_instrument_id، هر معامله باید دقیقاً متعلق به همان ابزار باشد.
- trade_id یکسان با محتوای یکسان فقط یک بار شمرده می‌شود. اگر یک شناسه با payload متعارض دیده شود، تمام نسخه‌های آن شناسه از محاسبه کنار گذاشته می‌شوند.
- sequence در صورت ارائه باید integer دقیق باشد؛ تعداد sequenceهای مفقود در sequence_gap_count گزارش می‌شود.

### دفتر سفارش
- snapshot باید timestamp تازه و معتبر داشته باشد؛ در صورت ارائه expected_instrument_id، instrument_id آن نیز باید منطبق باشد.
- تمام bid و ask levelهای ورودی بررسی می‌شوند. یک level خراب باعث کنار گذاشتن کل book می‌شود، چون ممکن است بهترین قیمت را پنهان کرده باشد.
- price level تکراری و دفتر قفل‌شده یا متقاطع پذیرفته نمی‌شود.
- levelها بر اساس قیمت مرتب می‌شوند؛ بهترین bid و ask برای spread استفاده می‌شوند.
- imbalance از N level برتر با تعداد برابر در دو سمت محاسبه می‌شود؛ top_level_imbalance فقط بهترین level هر سمت را می‌سنجد. مجموع همهٔ levelهای دریافتی در bid_available_depth_quantity و ask_available_depth_quantity جداگانه گزارش می‌شود.
- depth با واحد quantity خام ورودی گزارش می‌شود. تا وقتی قرارداد ابزار و تبدیل واحد اثبات نشده، quote notional از آن حدس زده نمی‌شود.

### محدودیت استنباط
این تابع OFI کامل بر اساس تغییرات متوالی book، cancellation flow یا absorption قطعی را پیاده‌سازی نمی‌کند. absorption همچنان فرضیه است، نه واقعیت مشاهده‌شده. score همیشه None است.

### تست‌های افزوده‌شده
تست age معاملات، trade ID تکراری و متعارض، sequence gap، جمع چند level، level نامعتبر، price تکراری، crossed book، تطبیق شناسهٔ ابزار و timestampهای Boolean یا اعشاری اضافه شد.

اجرای مجموعهٔ یکپارچهٔ سه‌فایلی Genesis در GitHub Actions در run 46240959361 با نتیجهٔ 189 passed in 0.45s موفق شد.


## ممیزی تکمیلی آغاز درس ۸ — ۳۰ نوامبر ۲۰۲۶

در شروع ممیزی اجرایی چهار مشکل/ابهام در رفتار کد شناسایی شد و اصلاح شد:

1. عمق نامتقارن دفتر سفارش: پیش از اصلاح، همهٔ bid levelها با همهٔ ask levelها جمع می‌شدند؛ اگر تعداد levelهای دو سمت متفاوت بود، imbalance به‌صورت مصنوعی به سمت دارای level بیشتر متمایل می‌شد. اکنون imbalance از N سطح برتر هر سمت استفاده می‌کند که N برابر حداقل تعداد levelهای دو سمت است. مجموع تمام levelهای دریافت‌شده فقط در فیلدهای جداگانهٔ available depth می‌آید.
2. ترتیب اعتبارسنجی sequence و trade ID: قبلاً شناسهٔ معامله پیش از اعتبارسنجی sequence در نقشهٔ dedup ثبت می‌شد؛ یک رکورد دارای sequence نامعتبر می‌توانست رکورد معتبر بعدی با همان ID را اشتباهاً duplicate کند. اکنون sequence قبل از ثبت trade ID اعتبارسنجی می‌شود و مقدار منفی نیز رد می‌شود.
3. ردیف‌های خراب trades: ورودی غیر-dict در فهرست معاملات قبلاً بی‌صدا از helper حذف می‌شد. اکنون هر ردیف غیر-dict و container نامعتبر در شمارندهٔ invalid ثبت می‌شود.
4. پنهان‌شدن خطای دفتر سفارش: اگر trades معتبر ولی book ارسالی نامعتبر بود، وضعیت کلی قبلاً ممکن بود available بماند. اکنون با وجود منبع معتبر دیگر، وضعیت partial می‌شود و خطای book در خروجی nested حفظ می‌شود.
5. آلودگی sequence diagnostics با tradeهای متعارض: sequenceها قبلاً پیش از فیلتر نهایی جمع‌آوری می‌شدند و trade ID متعارضِ حذف‌شده هنوز می‌توانست gap مصنوعی بسازد. اکنون sequence_gap_count پس از حذف تمام نسخه‌های ID متعارض و فقط از tradeهای باقی‌مانده محاسبه می‌شود.

### تست‌های جدید
- نامتقارن بودن تعداد bid/ask level و برابری N سطح مقایسه‌شده.
- اطمینان از اینکه sequence خراب، dedup شناسهٔ trade معتبر را مسموم نمی‌کند.
- حذف sequenceهای trade ID متعارض از gap calculation و تثبیت معنی gap count به تعداد مقادیر میانیِ مشاهده‌نشده.
- رد sequence منفی.
- ثبت ردیف malformed و وضعیت partial.
- partial شدن نتیجه در صورت book ارسالی crossed/locked همراه با trade معتبر.

### محدودیت‌های باز و صریح
- قرارداد venue، instrument_id، quote_currency، quantity_unit و contract_multiplier اکنون برای فعال‌شدن محاسبات اجباری و روی تمام tradeها و snapshot دفتر سفارش تطبیق می‌شود؛ بدون آن خروجی fail-closed است. sequence gap فقط با sequence_scope_id معتبر قابل محاسبه است.
- sequence_gap_count فقط وقتی محاسبه می‌شود که sequence_scope_id در context و تمام ردیف‌های دارای sequence حاضر و برابر باشد. علاوه بر آن، timestamp باید با افزایش sequence به‌صورت strict افزایش یابد؛ در غیر این صورت gap برابر null می‌شود. بدون scope، معامله برای notional می‌ماند اما sequence diagnostic نامعتبر/ناموجود ثبت می‌شود.
- آرشیوهای معمول OHLCV، دفتر سفارش تاریخی L2 کامل نمی‌سازند. تا زمان تأیید یک منبع تاریخی مستقل برای trade side و LOB event/depth، نتیجهٔ تاریخی/پیش‌بینانه برای order flow یا OFI ادعا نمی‌شود.
- OFI رویدادمحور، cancellation flow، absorption و spoofing هنوز پیاده نشده‌اند؛ از snapshot یا trade delta برای ادعای مشاهدهٔ آن‌ها استفاده نمی‌شود.

**وضعیت درس ۸: in_progress — بدون نمره.** تا رفع/مرزبندی قرارداد واحد و stream، اجرای Foundation CI و تکمیل بازبینی point-in-time، درس وارد میانگین نمرات نمی‌شود.


### تکمیل CI مرحلهٔ آغازین درس ۸

- Genesis: run 46413555315، موفق، 459 passed و 24 skipped.
- Foundation: run 46413554996، موفق، 283 passed؛ فایل‌های CHECKSUM آرشیوهای OHLCV دریافت و تأیید شدند. این داده‌ها دفتر سفارش تاریخی نیستند.
- ZIP Audit: run 46413554900، موفق.
- هر سه workflow کد/تست را روی commit نهایی `ef90953751b0383c6dd643d6764139e3f8fd4d4e` بررسی کردند. نمره درس ۸ همچنان ثبت نشده است.


### نتیجهٔ آخرین ممیزی تستی درس ۸

- Genesis run `46414294140` روی commit تست `b8bb922f27acb53afd796ed2d1a78ea7125ca4f3`: **462 passed, 24 skipped**.
- ZIP Audit run `46414294135` روی همان commit: موفق.
- Foundation run `46414294114` روی همان commit `b8bb922f27acb53afd796ed2d1a78ea7125ca4f3`: **286 passed**؛ checksum آرشیوهای OHLCV تأیید شد.
- هر سه workflow Genesis، Foundation و ZIP Audit روی commit `b8bb922f27acb53afd796ed2d1a78ea7125ca4f3` موفق‌اند. این CIها regression و صحت کد را تأیید می‌کنند، اما **تست تاریخی L2/Order Book یا OFI نیستند**.
- درس ۸ هنوز `in_progress` و بدون نمره است؛ تا قرارداد واحدها/بازار و scope جریان sequence تکمیل یا به‌صورت fail-closed محدود نشود و شواهد تاریخی مناسب بررسی نشوند، grade ثبت نمی‌شود.


## ممیزی سوم: قرارداد اجباری بازار و واحدها — ۳۰ نوامبر ۲۰۲۶

### تغییر رفتاری مهم

محاسبهٔ notional دیگر با `price × quantity` خام و بدون تعریف قرارداد انجام نمی‌شود. برای فعال‌شدن محاسبات درس ۸، caller باید `expected_market_context` را صریحاً ارسال کند که شامل تمام این فیلدهاست:

- `venue`: بازار/صرافی دقیق؛
- `instrument_id`: شناسهٔ دقیق ابزار در همان venue؛
- `quote_currency`: ارز مظنه؛
- `quantity_unit`: واحد quantity (مثلاً BTC یا قرارداد)؛
- `price_basis`: مبنای قیمت؛ در نسخه فعلی فقط `quote_per_quantity_unit` پذیرفته می‌شود؛
- `contract_multiplier`: ضریب مثبت و finite قرارداد.

هر trade و snapshot دفتر سفارش باید همین شش مشخصه را داشته باشد و دقیقاً با context مورد انتظار تطبیق کند. ردیف ناسازگار حذف و در `rejected.market_context_mismatch` ثبت می‌شود؛ دفتر سفارش ناسازگار با `market_context_mismatch` رد می‌شود. اگر context موجود/معتبر نباشد، خروجی `insufficient_data` است و هیچ notional محاسبه نمی‌شود.

فرمول notional پذیرفته‌شده فقط برای مبنای خطی `quote_per_quantity_unit` است:

`quote_notional = price × quantity × contract_multiplier`

مبنای inverse یا مبهم (از جمله قیمت به‌ازای قرارداد با فرمول متفاوت) در این نسخه رد می‌شود؛ نباید با فرمول خطی محاسبه شود.

مقدار خروجی در ارز `quote_currency` گزارش می‌شود (`notional_unit`). multiplier یک قرارداد از پیش تعریف‌شده در ورودی است و از داده حدس زده نمی‌شود. تطبیق context جلوی جمع‌زدن venue، ابزار، ارز مظنه، واحد quantity یا multiplier متفاوت را می‌گیرد؛ تبدیل خودکار بین بازارها انجام نمی‌شود.

`run_context(payload)` اکنون context را از `payload.order_flow_market_context` به درس ۸ منتقل می‌کند. اگر این payload موجود نباشد، درس ۸ عمداً دادهٔ کافی اعلام نمی‌کند. هیچ feed زنده‌ای فعال نشده و هیچ side effect معاملاتی اضافه نشده است.

### تست‌های افزوده‌شده
- رد محاسبهٔ notional در نبود context کامل.
- اعمال multiplier در محاسبهٔ quote notional.
- رد venue، quote currency، quantity unit و multiplier ناسازگار.
- رد orderbook دارای context متفاوت.
- عبور context از run_context همراه با تأیید `shadow_only` و غیرفعال‌بودن سفارش واقعی و mutation رادار.

### وضعیت پذیرش به‌روزشده
- [x] قرارداد اجباری venue / instrument / quote currency / quantity unit / contract multiplier.
- [x] محاسبهٔ notional فقط با multiplier تأییدشده و واحد quote مشخص.
- [x] تطبیق مستقل context در تمام tradeها و snapshot دفتر سفارش.
- [x] انتقال context از payload اصلی Genesis.
- [ ] اعتبارسنجی روی feed تاریخی مستقل trades + L2؛ آرشیوهای OHLCV جایگزین آن نیستند.
- [ ] OFI رویدادمحور و تغییرات سفارش/لغو فقط پس از دسترسی به دادهٔ LOB event واقعی.

**نکتهٔ سازگاری:** فراخوانی مستقیم `analyze_order_flow` بدون `expected_market_context` اکنون fail-closed و بدون notional است. مصرف‌کننده‌ها باید context کامل را اضافه کنند؛ این رفتار عمدی است تا حجم‌های ناسازگار هرگز بی‌صدا جمع نشوند.


## ممیزی چهارم: هم‌ترازی point-in-time معاملات و دفتر سفارش — ۳۰ نوامبر ۲۰۲۶

### جلوگیری از snapshot آینده

یک snapshot دفتر سفارش که timestamp آن بعد از آخرین معاملهٔ پذیرفته‌شده باشد، اکنون برای همان مجموعه معاملات رد می‌شود: `book.status = snapshot_after_latest_trade` و شاخص‌های imbalance/depth/spread آن null می‌شوند. این کار مانع استفاده از وضعیت بازاری می‌شود که در لحظهٔ آخرین معامله هنوز در دسترس نبوده است. snapshot معتبر باید در همان زمان یا پیش از آخرین معامله ثبت شده باشد؛ سن آن نیز باید در محدودیت max_age باقی بماند.

خروجی‌های تشخیصی جدید:
- `latest_trade_timestamp_ms`
- `book_trade_alignment`
- `book_age_at_latest_trade_ms`

### محدودکردن sequence به stream معتبر

وجود sequence عددی به‌تنهایی برای محاسبه gap کافی نیست. context بازار می‌تواند `sequence_scope_id` مشخص کند؛ اگر این شناسه در context یا رکورد معامله وجود نداشته باشد، یا برابر نباشد، معامله از notional حذف نمی‌شود اما sequence آن برای gap diagnostic کنار گذاشته و `rejected.sequence_scope_unverified` زیاد می‌شود. بنابراین `sequence_gap_count` بدون scope معتبر null خواهد بود.

همچنین timestampها باید با افزایش sequence به‌صورت strict افزایش یابند. اگر ترتیب زمانی و sequence با هم تعارض داشته باشند، `sequence_time_order_valid=false` و `sequence_gap_count=null` برمی‌گردد.

### تست‌های افزوده‌شده
- رد snapshot جدیدتر از آخرین معامله و پاک‌کردن شاخص‌های دفتر سفارش.
- پذیرش snapshot در همان زمان یا قبل از آخرین معامله و گزارش فاصله زمانی.
- رد snapshot stale.
- جلوگیری از gap calculation بدون stream scope معتبر.
- جلوگیری از gap calculation وقتی timestamp با ترتیب sequence سازگار نیست.

این منطق همچنان صرفاً snapshot-level validation است؛ replay کامل event-by-event دفتر سفارش و OFI/cancel flow هنوز پیاده نشده و نیازمند آرشیو واقعی L2 event است.


### ممیزی پنجم: مبنای قیمت و قراردادهای inverse

صرف دانستن quote currency، quantity unit و multiplier برای تعیین فرمول notional کافی نیست؛ قراردادهای inverse می‌توانند فرمول متفاوتی داشته باشند. به همین دلیل `price_basis` نیز به context اجباری اضافه شد. تنها مقدار پشتیبانی‌شده در این مرحله `quote_per_quantity_unit` است. مبنای inverse یا نامشخص باعث fail-closed شدن context یا رد trade می‌شود و هیچ تبدیل خودکاری انجام نمی‌شود.

تست‌ها اکنون context ناقص بدون price_basis و ردیف inverse را رد می‌کنند. این محدودیت عمدی است تا داده قراردادهای inverse با فرمول خطی اشتباه محاسبه نشود.


## ممیزی ششم: بازسازی آفلاین L2 و OFI سطح بهترین قیمت

تابع مستقل `replay_orderbook_diffs` اضافه شد و از `analyze_order_flow(..., depth_events=...)` و مسیر `run_context(payload.order_flow_depth_events)` قابل استفاده است. این تابع به یک snapshot کامل با `last_update_id` و ردیف‌های تغییر سطح قیمت نیاز دارد؛ هر ردیف شامل `first_update_id`، `last_update_id`، timestamp، side، price و quantity است.

رفتار replay:
- snapshot باید از همان venue/instrument/contract context باشد و در زمان مشاهده یا قبل از آن قرار داشته باشد.
- diffها به ترتیب update ID مرتب و با anchor snapshot پیوند داده می‌شوند؛ رکوردهایی که `last_update_id` آن‌ها از قبل در snapshot پوشش داده شده حذف می‌شوند. اولین diff جدید باید `snapshot_last_update_id + 1` را پوشش دهد و پس از آن هیچ شکاف sequence مجاز نیست. چند تغییر سطح قیمت با یک جفت update ID در یک گروه اعمال می‌شوند و timestampهای متناقض داخل یک گروه رد می‌شوند.
- eventهای آینده نسبت به `observed_at_ms` کنار گذاشته می‌شوند. در Binance ممکن است یک diff با update ID بالاتر از anchor، در receive time قبل از ثبت پاسخ REST snapshot رسیده باشد؛ بنابراین receive-time قدیمی‌تر از snapshot به‌تنهایی دلیل حذف نیست و پیوند با update ID معیار اصلی است. وارونگی زمان در میان diffها (بر اساس ترتیب update ID) موجب fail-closed می‌شود.
- مقدار quantity در diff مقدار جدید کل آن سطح است، نه delta؛ صفر یعنی حذف سطح.
- پس از هر گروه update، book به `max_depth` محدود می‌شود تا سطح‌های ghost خارج از محدوده در حافظه باقی نمانند.
- OFI فقط از تغییر صف بهترین bid/ask در هر گروه update محاسبه می‌شود (`top_of_book_queue_change_per_update_group`). این OFI سطح بهترین قیمت است، نه OFI چندسطحی یا پیش‌بینی قیمت.
- افزایش و کاهش quantity سطح‌ها جداگانه جمع می‌شوند؛ کاهش/حذف quantity به‌عنوان cancellation قطعی نام‌گذاری نمی‌شود، چون L2 به‌تنهایی کاهش ناشی از execution را از cancellation تفکیک نمی‌کند.
- اگر sequence gap، ردیف malformed یا متعلق به بازار دیگر، timestamp متناقض داخل یک update group، book crossed، context mismatch یا event-time regression رخ دهد، replay موفق اعلام نمی‌شود و OFI قابل استفاده برنمی‌گردد.

### تست‌های replay افزوده‌شده
- replay چند diff متوالی با چند level در یک update group و بررسی OFI.
- fail-closed روی sequence gap.
- رد event-time regression در برابر update ID.
- حذف سطح با quantity صفر و pruning بعد از هر update.
- رد context صرافی اشتباه.
- اتصال replay به `analyze_order_flow` و `run_context` با حفظ `SHADOW_ONLY` و عدم mutation رادار.

### منبع تاریخی کاندید — هنوز تأیید/مصرف نشده

مجموعهٔ عمومی `MaximumLeverage/crypto-lob-stream` در Hugging Face شامل Parquetهای ماهانهٔ depth diffs، trades و snapshots برای Binance BTCUSDT/ETHUSDT/SOLUSDT است و MIT اعلام شده است. مستند پروژه می‌گوید diffها باید با snapshot anchor بازسازی شوند، sequence continuity بررسی شود و پس از هر update book prune شود تا ghost levels انباشته نشوند. با این حال، قبل از استفاده در اعتبارسنجی این پروژه باید فایل خام واقعی دریافت و schema/timestamp semantics آن مستقل بررسی شود؛ README ابزار بین local receive time (`timestamp_ms`) و exchange event time (`exchange_ts`) تفاوت می‌گذارد، در حالی که preview دیتاست schema محدودتری نشان می‌دهد. تا زمان این بررسی، این منبع فقط candidate است و هیچ تست تاریخی L2 در پروژه ادعا نمی‌شود.

منابع بررسی‌شده:
- Dataset card: https://huggingface.co/datasets/MaximumLeverage/crypto-lob-stream
- Collector/replay code and schema: https://github.com/Goodie-Goody/crypto_lob_stream_pypi

**وضعیت درس ۸: in_progress — بدون نمره.** کد replay اکنون با دادهٔ مصنوعی regression-tested می‌شود؛ اعتبارسنجی مستقل روی Parquet تاریخی واقعی و OFI/cancellation interpretation همچنان باز است.


### نتیجه CI برای موتور replay (۳۰ نوامبر ۲۰۲۶)

- Genesis run `46416429769` روی commit تست `ca1d7ffa5c67fa88b9bb7459dcc6fa3fa4b43b04`: **484 passed, 24 skipped**.
- ZIP Audit run `46416429602` روی همان commit: موفق.
- Foundation تاریخی run `46416429759` روی همان commit در زمان این ثبت هنوز در حال دانلود آرشیوهای OHLCV و اجرای آزمون نهایی بود؛ تا پایان آن، نتیجهٔ Foundation برای این نسخه ثبت نمی‌شود.
- Genesis و ZIP Audit، تست‌های مصنوعی replay و integration را قبول کرده‌اند؛ این نتیجه معادل اعتبارسنجی روی آرشیو تاریخی L2 واقعی نیست.


## ممیزی هفتم: اتصال schema واقعی Goooddy crypto-lob-stream و محدودیت‌های بازار

### schema و نگاشت

adapter جدید `analyze_crypto_lob_stream_archive` و مسیر `run_context(payload.order_flow_archive)` به schema مستندشدهٔ dataset عمومی `Goooddy/crypto-lob-stream` وصل شده‌اند:
- فایل‌ها به‌صورت ماهانه و جدا برای `snapshots/{exchange}/{asset}`, `depth/{exchange}/{asset}` و `trades/{exchange}/{asset}` هستند.
- snapshot: `timestamp_ms`, `exchange`, `asset`, `side`, `price`, `quantity`, `last_update_id`.
- depth diff: `timestamp_ms`, `exchange_ts` (nullable), `exchange`, `asset`, `side`, `price`, `quantity`, `first_update_id`, `last_update_id`.
- trade: `timestamp_ms`, `exchange_ts` (nullable), `exchange`, `asset`, `trade_id`, `price`, `quantity`, `buyer_maker`.
- `buyer_maker=true` به aggressor=`sell` و `false` به aggressor=`buy` نگاشت می‌شود.

طبق مستند package، `timestamp_ms` ساعت دریافت محلی است و `exchange_ts` ساعت رویداد سمت صرافی (nullable) است. adapter برای ترتیب و هم‌ترازی همان `timestamp_ms` مشترک را به‌کار می‌برد، `exchange_ts` را فقط به‌عنوان provenance/کنترل کیفیت نگه می‌دارد و timestampهای دو clock را با هم مخلوط نمی‌کند. فیلد `exchange_ts` باید در schema حاضر باشد؛ null بودن مقدار مجاز است، اما حذف ستون یا مقدار غیرقابل‌تبدیل باعث partial/fail-closed می‌شود.

### محدوده صرافی‌های قابل replay

Replay فعلی به شناسه‌های واقعی update نیاز دارد. طبق مستند upstream، Coinbase و Kraken شناسهٔ ترتیبی exchange-assigned ندارند و این مقادیر ممکن است به‌صورت timestamp fallback باشند. برای جلوگیری از تعبیر timestamp به‌عنوان sequence واقعی، archive adapter فعلاً فقط این venueها را می‌پذیرد: Binance spot، Binance Futures، OKX، OKX swap، Bybit spot و Bybit linear. Coinbase و Kraken در این adapter با `unsupported_sequence_semantics` رد می‌شوند؛ تحلیل snapshot مستقل همچنان مسیر جداگانه خود را دارد.

### محدودیت عمق snapshot

یک snapshot محدود به N سطح، دفتر کامل همه قیمت‌ها را نشان نمی‌دهد. اگر پس از replay، بهترین bid پایین‌تر از کف bid اولیه یا بهترین ask بالاتر از سقف ask اولیه برود، سطوح خارج از پنجره ممکن است به قیمت بازار نزدیک‌تر باشند. اکنون خروجی `depth_window_exhausted` است و best price، spread و OFI قابل مصرف نمی‌دهد. default عمق برای adapter برابر 1000 سطح در هر سمت است؛ این تضمین نمی‌کند snapshot منبع واقعاً 1000 سطح داشته باشد.

### وضعیت دسترسی و اعتبارسنجی داده خام

dataset card فعلی مجوز MIT و پوشش چندصرافی را اعلام می‌کند و می‌گوید `exchange_ts` همراه `timestamp_ms` در depth/trades از نسخه package 0.9.0 اضافه شده است. README همچنین دربارهٔ نقص pipeline قدیمی Binance BTCUSDT/ETHUSDT/SOLUSDT در ژوئن تا اوت ۲۰۲۶ هشدار می‌دهد: حجم باقی‌ماندهٔ تخمینی به‌ترتیب حدود 93%، 88% و 52% بوده و برای ۵ ژوئیه ۲۰۲۶ یک وقفه ۴۳ دقیقه‌ای ثبت شده است. این دوره برای مبنای اعتبارسنجی اصلی مناسب نیست مگر اینکه هر فایل و gap جداگانه audit شود.

در بررسی فایل‌های منتشرشده روی شاخه main، پوشهٔ snapshot مربوط به Binance BTCUSDT فقط فایل‌های ماهانهٔ ژوئن، ژوئیه و اوت ۲۰۲۶ را نشان می‌داد. فایل Parquet خام در این اجرا دانلود/خوانده نشد؛ بنابراین adapter فعلاً با fixtureهای هم‌شکل با schema واقعی تست شده است، نه با دادهٔ تاریخی واقعی. ادعای replay تاریخی یا تطبیق مستقل snapshot به snapshot ثبت نمی‌شود.

منابع:
- Dataset card/schema/coverage/known limitations: https://huggingface.co/datasets/Goooddy/crypto-lob-stream
- Upstream package schema, timestamp semantics, and sequence support: https://github.com/Goodie-Goody/crypto_lob_stream_pypi
- CandleFeed docs independently describe Binance `U/u/pu`, snapshot straddles, segments, and finite-depth edge uncertainty; it is a different schema and is not yet connected: https://candlefeed.ai/docs/order-book/

### تست‌های افزوده‌شده
- نگاشت schema Parquet به adapter؛ side از buyer_maker؛ حفظ مرز timestamp_ms/exchange_ts.
- fail-closed برای schema قدیمی بدون ستون exchange_ts و رد exchange_ts غیرمعتبر.
- حذف داده venue/asset اشتباه.
- انتخاب آخرین snapshot قبل از زمان مشاهده.
- رد venueهایی که sequence واقعی ندارند.
- تشخیص exhausted شدن پنجرهٔ عمق snapshot.
- اجرای مسیر archive در Genesis با حفظ shadow-only و read-only.

**وضعیت درس ۸: in_progress — بدون نمره.** کد adapter و کنترل‌های جدید تا زمان تکمیل CI در حال اعتبارسنجی‌اند؛ دانلود و replay واقعی Parquet و audit مستقل پوشش/گپ‌ها هنوز blocker نهایی هستند.


## ممیزی هشتم: بازپخش واقعی فایل native با زنجیره eventId — ۳۰ نوامبر ۲۰۲۶

### مسیر جدید و دلیل انتخاب آن

آرشیو Parquet قبلی Goooddy برای Binance SOLUSDT در بررسی واقعی، snapshot داشت اما اولین updateهای پس از anchor با `last_update_id`های بسیار جلوتر شروع می‌شدند؛ replay صحیح باید آن را به‌خاطر شکاف sequence رد می‌کرد. آن مسیر به‌عنوان منبع اعتبارسنجی مثبت کنار گذاشته شد و تست مخصوص آن حذف شد؛ هیچ‌وقت برای گرفتن نتیجه سبز، کنترل شکاف sequence شل نشد.

برای داده واقعی از نمونه رایگان و keyless وب‌سایت CryptoStruct استفاده شد. فایل هر instrument/day در فرمت native یک خط header و سپس eventهای JSON-array دارد. این منبع eventها را با `prevEventId` و `eventId` به هم زنجیر می‌کند؛ ID می‌تواند opaque string باشد، پس در replay جدید هیچ فرضی درباره عددی یا افزایشی بودن آن نداریم و صرفاً برابری predecessor را کنترل می‌کنیم. timestamp دریافت (`adapterTimestamp`, ns) و timestamp صرافی (`exchangeTimestamp`, ns) دو clock جدا هستند؛ `adapterTimestamp` هم الزاماً monotonic نیست، پس ترتیب فایل و زنجیره eventId حفظ می‌شود و exchange timestamp برای sort/align استفاده نمی‌شود.

### پیاده‌سازی جدید

- `replay_cryptostruct_orderbook_events` پیام‌های نوع 0 (snapshot)، 1 (book update) و 5 (instrument state) را در ترتیب اصلی فایل replay می‌کند.
- هر snapshot یک reset کامل book و anchor جدید eventId است؛ بعد از state=`ERROR`، updateهای incremental کنار گذاشته می‌شوند تا snapshot بعدی book را دوباره معتبر کند.
- هر update باید `prevEventId` برابر آخرین `eventId` پذیرفته‌شده داشته باشد؛ در غیر این صورت `event_chain_gap` و fail-closed رخ می‌دهد.
- هر update یک batch اتمیک است؛ quantity مقدار مطلق جدید است و صفر سطح را حذف می‌کند.
- رویدادهای بعد از `observed_at_ns`، به‌علت حفظ زنجیره، با اولین event آینده در ترتیب فایل truncate می‌شوند؛ پیام‌های بعدی، حتی اگر timestamp پایین‌تری داشته باشند، از آن نقطه به بعد استفاده نمی‌شوند.
- `analyze_cryptostruct_native_archive` header را بررسی می‌کند، base/quote underlying را از شناسه‌های header استخراج می‌کند، multiplier را می‌خواند و قراردادهای inverse/quanto را در این مسیر رد می‌کند. در نتیجه فرمول notional فقط برای قرارداد خطی قابل پشتیبانی فعال می‌شود.
- در event نوع 2، side صفر به aggressor buy و side یک به aggressor sell نگاشت می‌شود. قیمت و مقدار معامله با multiplier تأییدشده به quote notional تبدیل می‌شود.
- مسیر `run_context(order_flow_cryptostruct_native_archive)` به Genesis اضافه شده و همچنان `SHADOW_ONLY`, read-only و بدون سفارش واقعی است.
- OFI همچنان فقط تغییر صف بهترین bid/ask در هر depth event است؛ نه multi-level OFI و نه پیش‌بینی قیمت. کاهش سطح را cancellation قطعی نمی‌نامیم.

### نتیجه بازپخش روی فایل واقعی

فایل نمونه رایگان Binance Spot ETHUSD از روز `2026-11-23` با instrument ID `2431025` دریافت و در GitHub Actions مستقیماً از endpoint عمومی نمونه‌ها دانلود شد:

- اندازه فایل فشرده: `15,037,340` بایت.
- SHA-256: `32fcf1c3dbf81d2b3184692d9f529f7bdc07a377e6edf461c8395bf56b1fdb22`.
- header واقعی: `exchange_code=binance_spot`, `code=ETHUSD`, `type=spot`, `is_inverse=false`, `is_quanto=false`, `multiplier=1`, base=`ETH`, quote=`USD`.
- یک snapshot segment معتبر و 500 book update پیوسته replay شد؛ آخرین event ID برابر `71996765` بود.
- سه پیام trade و سه fill پذیرفته شد؛ buy notional برابر `1019.228105 USD`، sell notional در این prefix برابر `0 USD` بود.
- مجموع OFI سطح بهترین قیمت در همین prefix برابر `1.3287` شد؛ best bid=`1720.87`, best ask=`1721.62`.
- وضعیت خروجی `available` بود؛ این نتیجه فقط صحت parser، تبدیل واحد و replay زنجیره روی این prefix واقعی را تأیید می‌کند، نه کیفیت آماری پیش‌بینی یا عملکرد معاملاتی.

تست واقعی GitHub Actions: run `46422608559`، موفق، `1 passed`. تست با فایل واقعی و نه fixture ساختگی اجرا شد.

### CI همان نسخه

- Genesis run `46422442066`: موفق، **502 passed, 24 skipped**.
- Foundation run `46422444065`: موفق، **326 passed** (شواهد این workflow عمدتاً OHLCV است؛ نباید آن را L2 دانست).
- ZIP Audit run `46422442245`: موفق.
- Real CryptoStruct native L2 run `46422608559`: موفق، **1 passed** روی فایل واقعی ETHUSD.

### چه چیزی هنوز تمام نشده؟

1. اعتبارسنجی گسترده‌تر روی چند روز، چند نماد و چند venue؛ در حال حاضر فقط یک روز spot و یک prefix 500-update بررسی شده است.
2. پوشش کامل انواع قرارداد linear در کنار spot و نگاشت جداگانهٔ inverse/quanto؛ مسیر native فعلی عمدی آن‌ها را رد می‌کند.
3. cancellation/replenishment واقعی و تفکیک حجم حذف‌شده بر اثر execution از cancel؛ نیازمند مدل و cross-check مستقل trade/book در سطح رویداد.
4. OFI چندسطحی، هم‌ترازی دقیق cross-topic و ممیزی session resetهای طولانی‌تر.
5. کنترل کیفیت trade eventهای بیشتر؛ prefix فعلی فقط سه trade پذیرفته‌شده داشت و برای ارزیابی آماری کافی نیست.

**وضعیت درس ۸: in_progress — بدون نمره.** برای نخستین بار replay موفق روی فایل واقعی L2 ثبت شد؛ اما پوشش چندروزه/چندبازاری و تفکیک cancellation/exec و ممیزی کامل order-flow هنوز blockers هستند. درس ۸ هنوز وارد grade registry و میانگین نشده است.

### منابع فنی
- CryptoStruct API: دریافت نمونه‌های رایگان با endpoint عمومی `GET /api/samples` و مسیر دانلود بدون احراز هویت: https://cryptostruct.com/docs/api
- نمونه‌های روز کامل و مشخصات دانلود: https://cryptostruct.com/download
- قالب event، snapshot، update، trade، state و semantics زنجیره: https://docs.cryptostruct.com/market-data-api/protocol/
- مرجع جزئیات فایل روزانه، header، قراردادها و artifactهای timestamp: https://cryptostruct.com/skills/cryptostruct-market-data/references/day-file-format.md


## ممیزی نهم: تأیید میان‌صرافی و قرارداد Perpetual روی داده واقعی — ۳۰ نوامبر ۲۰۲۶

### دومین آرشیو واقعی: Hyperliquid BTC Perpetual

نمونه رایگان CryptoStruct برای `instrumentId=360000`، نماد `BTC`، venue=`hyperliquid` و تاریخ `2026-11-23` دانلود شد. Header واقعی، قرارداد را `perpetual`، خطی (`is_inverse=false`, `is_quanto=false`) با multiplier=1 و base=`BTC` / quote=`USDC` نشان می‌دهد.

- فایل فشرده: `55,681,912` بایت.
- SHA-256: `9dc3d988c87b031c507fe5132fb6384d355de85510bc038b0760a3cf750d3a69`.
- یک snapshot segment و **300 update پیوسته** با زنجیره opaque event ID replay شد؛ آخرین ID=`8677151935170926826`.
- در همین prefix، **229 trade message و 449 fill** پذیرفته شد.
- buy notional=`1,522,844.46392 USDC`؛ sell notional=`507,207.30310 USDC`.
- OFI سطح بهترین قیمت=`305.24287`؛ best bid=`61290` و best ask=`61291`.
- نتیجه `available` بود.

### مرز عمق snapshot و دلیل توقف روی 300 update

این snapshot Hyperliquid در این نمونه 25 سطح bid و 15 سطح ask داشت. بررسی prefixهای افزایشی نشان داد replay تا 300 update معتبر و available است؛ در 400 update، بهترین قیمت از محدوده اولیه snapshot عبور می‌کند و موتور `depth_window_exhausted` می‌دهد. این fail-closed رفتار صحیح است: خارج از عمق ثبت‌شده نمی‌توان مطمئن بود levelهای ثبت‌نشده‌ای نزدیک‌تر به بازار وجود ندارند. بنابراین آزمون معتبر روی 300 update متوقف شد؛ 500 update را به زور از snapshot محدود عبور ندادیم.

### جمع‌بندی شواهد واقعی دو بازار

| بازار | نوع قرارداد | Update معتبر | Trade message | Fill پذیرفته‌شده | Quote | وضعیت |
|---|---|---:|---:|---:|---|---|
| Binance Spot ETHUSD | Spot, linear | 500 | 3 | 3 | USD | available |
| Hyperliquid BTC | Perpetual, linear | 300 | 229 | 449 | USDC | available |

این دو تست، replay زنجیره event ID، استخراج واحد قرارداد از header، کنترل snapshot depth، محاسبه top-of-book OFI و استخراج trade aggressor را روی دو venue واقعی و دو نوع بازار تأیید می‌کنند. این اعداد صرفاً مقادیر مشاهده‌شده در دو prefix تاریخی‌اند؛ نه پیش‌بینی آینده، نه احتمال موفقیت، نه ارزیابی سوددهی.

### CI نهایی این مرحله

- Genesis run `46424384526`: موفق، **504 passed, 24 skipped**.
- ZIP Audit run `46424384517`: موفق.
- Real CryptoStruct archive run `46424384573`: موفق، **2 passed**؛ هر دو فایل واقعی دانلود و در همان run replay شدند.
- Foundation run `46423340582`: موفق، **328 passed** روی همان نسخه کد؛ این workflow آزمون‌های OHLCV/regression است و آن را به‌عنوان تست L2 نمی‌شماریم.

### موانع باقیمانده درس ۸

1. هنوز فقط یک روز نمونه از هر venue و یک prefix محدود از هر فایل بررسی شده؛ لازم است چند روز متوالی و چند وضعیت بازار (آرام/پرنوسان/قطع اتصال/بازگشت snapshot) اضافه شود.
2. snapshotهای کم‌عمق، مثل Hyperliquid sample حاضر، زودتر depth-window exhausted می‌شوند؛ نیاز به سیاست نمونه‌برداری/segmenting و ارزیابی چند snapshot معتبر وجود دارد.
3. OFI چندسطحی و تحلیل صف خارج از بهترین bid/ask هنوز پیاده نشده.
4. تفکیک کاهش depth ناشی از execution از cancellation واقعی نیازمند cross-match کامل book event و trade event در یک زمان‌بندی واحد است؛ فعلاً cancellation قطعی گزارش نمی‌شود.
5. قراردادهای inverse/quanto عمداً رد می‌شوند تا فرمول notional اشتباه اعمال نشود؛ فرمول‌های مستقل آن‌ها هنوز توسعه و تست نشده‌اند.
6. تعداد tradeهای Binance Spot در prefix انتخاب‌شده کم بود (3 fill)، بنابراین آن prefix برای تحلیل آماری جریان معامله کافی نیست؛ Hyperliquid prefix تعداد بیشتری fill داشت، اما باز هم فقط یک روز/یک نمونه است.

**وضعیت درس ۸: in_progress — بدون نمره.** برای نخستین بار دو بازار واقعی (Spot و Perpetual) از دو venue با موفقیت replay و آزمون شده‌اند؛ پوشش چندروزه، بازارهای بیشتر، OFI چندسطحی و cancellation/execution attribution هنوز مانع تأیید نهایی هستند.


## ممیزی نهایی، انتساب محافظه‌کارانه و ثبت نمره — ۳۰ نوامبر ۲۰۲۶

- مسیر `replay_cryptostruct_orderbook_events` اکنون کاهش عمق دفتر را فقط با تطبیق دقیق exchange timestamp، قیمت و سمت book مصرف‌شده با fill معامله تطبیق می‌دهد؛ این تطبیق صرفاً candidate coincidence است و اثبات اجرای علی نیست.
- شناسه‌های تکراری fill با fingerprint یکسان دوباره شمرده نمی‌شوند؛ شناسهٔ متعارض یا نامعتبر، معیارهای attribution را fail-closed و null می‌کند. نبود exchange timestamp نیز match ایجاد نمی‌کند و جداگانه گزارش می‌شود.
- آزمون‌های جدید برای تطبیق دقیق، سمت اشتباه، اختلاف یک نانوثانیه، ترتیب arrival متفاوت، dedup، شناسهٔ متعارض و timestamp مفقود اضافه شده‌اند.
- CI نهایی روی commit `6109df32c04a7eda6b155abf041151d9610a718e`: Genesis run `46425601651` موفق با **512 passed, 24 skipped**؛ آرشیوهای native L2 run `46425601662` موفق با **2 passed**؛ Foundation run `46425601741` موفق با **336 passed**؛ ZIP Audit run `46425601683` موفق.
- شواهد آرشیوی: Binance Spot ETHUSD با 500 update و 3 fill؛ Hyperliquid BTC perpetual با 300 update و 449 fill. هر دو آرشیو checksum-verified و replay شده‌اند. مرز عمق snapshot در Hyperliquid پس از 300 update رعایت شده و replay به‌زور از آن عبور نکرده است.
- نمرهٔ نهایی درس ۸: **۹ از ۱۰**. یک امتیاز کسر شده چون OFI فعلاً top-of-book است، پوشش واقعی فقط یک روز/بازهٔ محدود از هر venue است، و cancellation از execution به‌صورت قطعی قابل تفکیک نیست. محدودیت‌ها شفاف‌اند و به‌عنوان خروجی ناموجود/غیرقابل استنتاج نگه داشته می‌شوند؛ باگ شناخته‌شده یا مانع باز در محدودهٔ درس باقی نمانده است.
- میانگین درس‌های تأییدشدهٔ ۳ تا ۸: **۹٫۳۳ از ۱۰**؛ شش درس واجد شرایط‌اند و ۵۸ درس دیگر بدون نمره از میانگین خارج‌اند.
- تمام مسیرها shadow-only/read-only هستند؛ هیچ live feed، WebSocket، polling یا سفارش واقعی فعال نشده است. نمره کیفیت پیاده‌سازی و ممیزی را می‌سنجد، نه پیش‌بینی، سودآوری یا مجوز معامله.

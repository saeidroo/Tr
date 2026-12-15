# Storm Genesis — دفتر ثبت و نقشهٔ بازسازی درس‌ها

این فایل مرجع وضعیت بازسازی درس‌های ۱ تا ۶۴ است. شمارهٔ درس به‌تنهایی دلیل وجود کد نیست؛ هر درس باید به تابع واقعی، قرارداد ورودی/خروجی، تست و شواهد اجرایی متصل شود.

## قوانین ثابت

- **سیاست قطعی داده:** تا پایان ساخت و ممیزی تمام ۶۴ درس، فقط دادهٔ تاریخی/آرشیوشده و fixtureهای برچسب‌خورده مجاز است. هیچ API، WebSocket، stream یا polling زنده برای Genesis در این مرحله ساخته، متصل یا اجرا نمی‌شود. درگاه دادهٔ زنده به‌طور کامل به مرحلهٔ پس از تکمیل پروژه و فعال‌سازی برنامه موکول است. جزئیات در `DATA_SOURCE_POLICY_FA.md` ثبت شده است.

- شرط پذیرش همهٔ درس‌ها: خروجی هر درس باید evidence قابل ممیزی برای نمرهٔ نهایی ۱ تا ۱۰ و verdict تیک/رد/نامشخص Genesis فراهم کند؛ تا پیش از اعتبارسنجی، نمره null و verdict=UNKNOWN است.
- آموزش و تحلیل کندل‌های روزهای قبلِ موجود در برنامه، ورودی اجباری ارزیابی نهایی است؛ هم دانش الگوهای آموزشی و هم شواهد واقعی کندل‌های روزانهٔ کاملاً بسته‌شده باید لحاظ شوند.
- کندل روزانهٔ باز، دادهٔ آینده، timezone نامشخص و ویژگی تکراری نباید امتیاز بسازند؛ هم‌پوشانی با هندسهٔ کندل/بازده/حجم باید از دوباره‌شماری جلوگیری کند.
- قرارداد کامل این الزام در `GENESIS_SCORING_AND_PREVIOUS_DAY_CANDLES_FA.md` ثبت شده است.

- ورودی‌های مجاز ارزیابی Genesis شامل نامزدهای تحویل‌داده‌شده از Radar و نیز دارایی‌ای است که کاربر صریحاً در بخش «تحلیل» انتخاب می‌کند. هر دو مسیر باید از adapter مشترک، موتور و معیارهای یکسان عبور کنند؛ منشأ ورودی (`radar` یا `manual_analysis`) باید حفظ و در sidecar ثبت شود. تا زمان تست end-to-end اتصال UI/API، مسیر تحلیل دستی عملیاتی تلقی نمی‌شود.
- Genesis خودش دارایی یا نامزد کشف/انتخاب نمی‌کند و اجازهٔ تغییر عضویت، ترتیب، تعداد یا رتبهٔ Radar را ندارد. ارزیابی دستی نیز نباید Radar را تغییر دهد.
- نتیجهٔ Genesis باید به شکل sidecar کنار همان نامزد ارائه شود.
- حالت اجرا SHADOW_ONLY است؛ سفارش واقعی غیرفعال می‌ماند.
- دادهٔ ناقص، کهنه، آینده‌نگر یا فاقد منشأ معتبر باید unavailable/unknown بماند؛ دادهٔ ساختگی ممنوع است.
- امتیاز ۱ تا ۱۰ تا زمان تعریف معیار، کالیبراسیون و آزمون خارج از نمونه نباید به‌عنوان احتمال سود نمایش داده شود.
- مدل پایهٔ ۱۳ ویژگی بدون تغییر می‌ماند؛ ویژگی‌های توسعه‌ای در مسیر مستقل قرار می‌گیرند.
- ارزیابی باید point-in-time باشد و از look-ahead و survivorship bias جلوگیری کند.
- تغییر هر درس باید تست مستقل و گزارش قابل بازتولید داشته باشد.

## ساختار اجباری هر درس

1. هدف و سؤال دقیقی که درس پاسخ می‌دهد.
2. تعریف اصطلاحات و فرمول‌ها.
3. قرارداد ورودی و واحد هر فیلد.
4. اعتبارسنجی timestamp، منشأ و کیفیت داده.
5. الگوریتم واقعی و تابع اجرایی.
6. قرارداد خروجی و معنای statusها.
7. محدودیت‌ها و مواردی که نباید استنباط شوند.
8. تست‌های مثبت، منفی، مرزی و دادهٔ ناقص.
9. اتصال مشخص به موتور Genesis.
10. وضعیت ثبت، اجرای تست و commit.

## گزارش اجرای واقعی تست‌ها

- اجرا در GitHub Actions روی Python 3.11 انجام شد؛ فرمان: `python -m pytest -q tests/test_storm_genesis_foundation.py tests/test_storm_genesis_context.py tests/test_storm_genesis_market_structure.py`.
- نتیجهٔ اجرای اولیه روی commit `0862eea6160c8aa3880f42306cbbe5f060727ae6`: `54 passed in 0.16s`.
- تست رگرسیون ورودی نقدشوندگی منفی اضافه شد؛ اجرای آن روی commit `c6fb980a00934add1f51bd48345a7cc27ba01321` با نتیجهٔ `1 failed, 54 passed` باگ را آشکار کرد: `spread_bps=-2` بدون رد شدن وارد خروجی می‌شد.
- اصلاح در commit `ed5c894027fc66aa27f69168bf6355e12ddc5dbc` انجام شد؛ اجرای مجدد روی GitHub Actions run `46196018228` نتیجه داد: **`55 passed in 0.14s`**.
- این نتیجه فقط تست‌های موجود در سه فایل تست Genesis را تأیید می‌کند؛ پوشش خطی/شاخه‌ای کامل، تست یکپارچه با Radar، رابط برنامه، دادهٔ زنده و اعتبارسنجی آماری خارج از نمونه را اثبات نمی‌کند.

## نقشهٔ فعلی بر اساس سورس قابل مشاهده در شاخهٔ main

| درس | موضوع فعلی | کد واقعی قابل مشاهده | وضعیت اولیه |
|---:|---|---|---|
| ۱ | هویت ابزار و ریزساختار بازار | `storm_genesis_market_structure.py` | کد و تست موجود؛ کل مجموعهٔ تست Genesis در GitHub Actions: 55 passed |
| ۲ | هندسهٔ کندل | `storm_genesis_foundation.py` / `analyze_candles` | کد و تست موجود؛ اجرای تست نیازمند تأیید |
| ۳ | بازده و ریسک تاریخی | `storm_genesis_foundation.py` / `analyze_return_risk` | کد و تست موجود؛ مستند درس ثبت شد؛ اجرای تست نیازمند تأیید |
| ۴ | کیفیت حجم و نقدشوندگی مشاهده‌شده | `storm_genesis_foundation.py` / `analyze_volume_quality` | کد و تست موجود؛ تست رگرسیون منفی اضافه و باگ رد کردن spread/depth منفی اصلاح شد؛ کل مجموعهٔ تست Genesis: 55 passed |
| ۵ | سوئینگ‌های تأییدشده و ساختار روند | `storm_genesis_foundation.py` / `detect_swings`, `run_foundation` | تکمیل و تأیید شد؛ نمره ۹/۱۰؛ تست تاریخی BTC/ETH در روزانه، ساعتی و ۱۵ دقیقه‌ای؛ Foundation: 197 passed؛ Genesis: 440 passed, 10 skipped؛ محدودیت BOS/CHoCH/MTF ثبت شد |
| ۶ | رژیم نوسان | `storm_genesis_context.py` / `analyze_volatility_regime` | تکمیل و تأیید شد؛ نمره ۱۰/۱۰؛ interval اجباری، مرجع percentile فقط از دادهٔ قبلی، تست low/normal/high و آرشیوهای BTC/ETH روزانه/ساعتی/۱۵دقیقه‌ای؛ Foundation: 265 passed؛ Genesis: 447 passed, 17 skipped؛ ZIP Audit موفق |
| ۷ | نواحی حمایت و مقاومت | `storm_genesis_context.py` / `build_support_resistance_zones` | تکمیل و تأیید شد؛ نمره ۹/۱۰؛ interval اجباری، gap fail-closed، خوشه‌بندی قطعی با عرض محدود، تست‌های مرزی و تاریخی BTC/ETH در سه تایم‌فریم؛ Foundation 278 passed، Genesis 453 passed/24 skipped، ZIP Audit موفق |
| ۸ | جریان سفارش و دفتر سفارش | `storm_genesis_context.py` / `analyze_order_flow` | کد v2؛ تست‌های قبلی و regressionهای تازه؛ age filter، aggressor صریح، trade-ID dedup/conflict، sequence gaps، اعتبارسنجی همهٔ levelها، عمق چندسطحی و instrument check اختیاری؛ OFI کامل/cancellation flow پیاده نیست |
| ۹ | زمینهٔ مشتقات | `storm_genesis_context.py` / `analyze_derivatives_context` | کد v2؛ تست‌های قبلی و regressionهای تازه؛ freshness/unit/instrument checks، OI delta فقط در واحد یکسان، liquidation side محدود، event-ID dedup/conflict و totals تفکیک‌شده؛ cascade/squeeze پیاده نیست |
| ۱۰ | پهنای بازار | `storm_genesis_context.py` / `analyze_market_breadth` | کد v2؛ تست‌های قبلی و regressionهای تازه؛ snapshot مشترک، freshness و duplicate symbol checks؛ BTC dominance فقط با metadata ساختاری کامل و market cap تمام اعضا؛ اصالت provider یا universe تاریخی کامل هنوز اثبات نشده است |
| ۱۱ | همبستگی بازار و ارتباط بین دارایی‌ها | `storm_genesis_advanced.py` / `analyze_market_correlation` | **تکمیل و تأیید شد؛ نمره ۹/۱۰**؛ Pearson/beta و rolling 30/60/90، exact timestamp join، availability و metadata compatibility؛ Genesis 543 passed/24 skipped؛ replay واقعی ۹۲ بازده BTC/ETH با checksum؛ محدودیت دو دارایی/یک venue و نبود Spearman/residual ثبت شد |
| ۱۲ | رژیم بازار و هم‌زمانی روندها | `storm_genesis_advanced.py` / `synthesize_market_regime` | پیاده‌سازی تقویت‌شده با کنترل timestamp/freshness و chronology اختیاری، صحت interval/point-in-time، شمارش سازگار breadth، طبقه‌بندی aligned/divergent/fragmented/unknown، تفکیک رأی‌دهنده از context؛ تست منفی/مرزی و replay آرشیو BTC/ETH روزانه؛ aggregation بدون score یا رأی مستقل؛ HMM و persistence چندsnapshot خارج از دامنه |
| ۱۳ | فشار نقدشوندگی و جریان سرمایه | `storm_genesis_advanced.py` / `analyze_liquidity_stress_and_capital_flow` + `analyze_binance_bookdepth_depth_stress` | baseline prior-only و persistence با reset در gap؛ freshness جدا برای book و flow؛ dedup در scope منبع+event؛ آرشیو واقعی Binance BookDepth با باندهای ±۱٪ برای فشار عمق؛ spread از این آرشیو قابل استخراج نیست و `unknown` می‌ماند؛ capital flow اصالت‌سنجی‌شده یا رأی خرید/فروش نیست؛ VWAP/slippage و اتصال مستقل transfer feeds خارج از دامنهٔ تأیید فعلی |
| ۱۴ | اهرم، لیکوییدیشن و آبشار کاهش اجباری موقعیت‌ها | `storm_genesis_advanced.py` / `analyze_leverage_liquidation_cascade` | تأییدشده با نمرهٔ کیفیت پیاده‌سازی ۸/۱۰؛ baseline نقدشوندگی با حداقل ۳ snapshot قبلی، حداقل span و حداکثر gap؛ کنترل هویت/زمان/ترتیب؛ feed نمونه‌برداری‌شده هرگز تأیید آبشار بازار نمی‌دهد؛ replay تاریخی واقعی Binance USD-M برای liquidation + OI + L2 با ۶۱ نمونهٔ معتبر و صفر sequence gap؛ Genesis در feed ناقص abstain می‌کند. محدودیت‌ها: Mark Price، maintenance tiers و تأیید چندvenue/causality. جزئیات: `LESSON_14_LEVERAGE_LIQUIDATION_CASCADE_FA.md` |
| ۱۵ | سلامت داده‌های بازار، نرمال‌سازی OHLCV و بازسازی امن تایم‌فریم | `storm_genesis_advanced.py` / `analyze_data_integrity` به‌علاوهٔ normalizer/resampler اصلی در `storm_genesis_foundation.py` | adapter درس ۱۵ همان normalizer/resampler اصلی را فراخوانی می‌کند؛ quality gate، gap/rejection، interval و resampling را گزارش می‌کند؛ no synthetic fill و provider authentication همچنان محدودیت صریح‌اند |
| ۱۶–۱۹ | ماژول توسعه‌یافتهٔ رویداد، احساسات، عرضه و هزینهٔ اجرا | `storm_genesis_extended.py` | کد موجود؛ اتصال دادهٔ واقعی و ممیزی کامل جداگانه لازم است |
| ۲۰ | checkpoint هماهنگی | `storm_genesis_consensus.py` | غیررأی‌دهنده |
| ۲۱–۲۴ | ساختار چندتایم‌فریمی، سلامت venue، فعالیت شبکه، walk-forward | `storm_genesis_research.py` | کد و تست موجود؛ بدون فعال‌سازی امتیاز |
| ۲۵ | تجمیع شواهد | `aggregate_genesis_evidence` | هماهنگ‌کننده، غیررأی‌دهنده |
| ۲۶–۲۹ | یادگیری کندل روز قبل، خوشه‌بندی نوسان، قدرت نسبی، تمرکز ریسک | `storm_genesis_market_dynamics.py` | درس ۲۷ و ۲۸ تأیید CI و آرشیو واقعی؛ درس ۲۶ و ۲۹ هنوز بدون نمره |
| ۳۰ | ممیزی یکپارچگی درس‌های ۱ تا ۲۹ | `coordinate_lessons_1_to_29` | غیررأی‌دهنده؛ SHADOW_ONLY |
| ۳۱ | ارزش حراج و VWAP حجمی | `analyze_auction_value` | کد و تست؛ توصیفی و point-in-time |
| ۳۲ | ریسک دنبالهٔ نزولی VaR/ES | `analyze_downside_tail_risk` | کد و تست؛ تاریخی، بدون پیش‌بینی |
| ۳۳ | سلامت peg استیبل‌کوین | `analyze_stablecoin_peg_integrity` | کد و تست؛ قیمت بازار، نه اثبات ذخایر |
| ۳۴ | سلامت عملیاتی venue | `analyze_venue_operational_health` | کد و تست؛ heartbeat و sequence |
| ۳۵ | رأی اجماعی متوازن دامنه‌های ۱ تا ۳۴ | `coordinate_lessons_1_to_34` | هماهنگ‌کنندهٔ غیررأی‌دهنده؛ رأی شواهد، نه تیک معامله |
| ۳۶ | فشار هزینهٔ نگهداری قرارداد دائمی (Funding Pressure) | `storm_genesis_lessons_36_40.py` / `analyze_funding_pressure` | پیاده‌سازی و تست CI؛ side-aware، چندمنبع/چندvenue، کنترل شناسهٔ شواهد و تازگی قدیمی‌ترین مشاهده؛ استقلال منبع تأییدنشده؛ بدون score/forecast؛ بازپخش تاریخی واقعی هنوز لازم است |
| ۳۷ | سطح نوسان ضمنی اختیار معامله (Options Volatility Surface) | `storm_genesis_lessons_36_40.py` / `analyze_options_volatility_surface` | پیاده‌سازی اولیه و تست CI؛ جفت Call/Put، دلتا نزدیک ۲۵، skew و term structure، کنترل snapshot skew و freshness قدیمی‌ترین ورودی؛ منبع و evidence provenance؛ بدون پیش‌بینی قیمت؛ بازپخش تاریخی و کالیبراسیون آستانه‌ها هنوز لازم است |
| ۳۸–۴۰ | تاب‌آوری نقدشوندگی، basis اسپات/پرپچوال، هماهنگ‌کنندهٔ نهایی ۱ تا ۳۹ | `storm_genesis_lessons_36_40.py` | کد و تست موجود؛ ممیزی و replay هر درس باید جداگانه تکمیل شود؛ درس ۴۰ غیررأی‌دهنده و SHADOW_ONLY |
| ۴۱–۶۴ | در انتظار توسعهٔ مرحله‌ای | ماژول‌های درس‌های ۴۱ تا ۶۴ | وضعیت هر درس فقط پس از پیاده‌سازی، تست و ثبت شواهد تعیین می‌شود |

## ترتیب توسعه

- ابتدا درس‌های ۱ تا ۱۰: بازبینی رفتار، قراردادها، تداخل مفهومی و اجرای واقعی تست‌ها.
- سپس طراحی و پیاده‌سازی درس ۱۱ به بعد بر اساس نقشهٔ آموزشی معتبر و بدون تکرار درس‌های موجود.
- پس از تثبیت درس‌ها، ساخت adapter واحد، خروجی استاندارد شواهد و sidecar رادار.
- در پایان، بستهٔ ZIP بازتولیدپذیر، manifest هش فایل‌ها، راهنمای نصب/بازگشت و گزارش تست تهیه می‌شود.

## شرط خروجی نهایی هر نامزد Radar

هر درس باید شواهد خود را با lesson_id و زمان/منشأ داده تحویل دهد. موتور نهایی فقط پس از پوشش و اعتبارسنجی کافی، `genesis_score` از ۱ تا ۱۰ و `APPROVE`/`REJECT`/`UNKNOWN` را کنار همان نامزد نشان می‌دهد. این نشان sidecar است و هرگز عضویت یا رتبهٔ Radar را تغییر نمی‌دهد. آموزش کندل‌های روزهای قبل یکی از حوزه‌های اجباری امتیاز است.

## وضعیت اتصال

در نسخهٔ فعلی کدهای پایه، خروجی‌های درس‌ها عمدتاً توصیفی‌اند و امتیاز نهایی ندارند. اتصال واقعی به API و رابط Radar هنوز در این مخزن اثبات نشده است. تا زمان بررسی سورس کامل برنامه، هیچ ادعای اتصال UI یا API مجاز نیست.


## گزارش ممیزی اجرایی درس‌های ۱ تا ۵ — 2026-11-29

- کد و تست‌های موجود از GitHub main خوانده و تطبیق داده شدند؛ هیچ نصب یا اجرای محلی روی رایانهٔ کاربر لازم نبود.
- درس ۱: ماژول microstructure و تست‌های آن در مجموعهٔ یکپارچه اجرا شد؛ در این دور باگ تازه‌ای در تست‌های موجود این درس کشف نشد.
- درس ۲: کندل با close_time_ms <= open_time_ms اکنون در normalizer رد می‌شود.
- درس ۳: min_returns اعشاری/boolean اکنون invalid_request می‌دهد.
- درس ۴: baseline_window اعشاری/boolean رد می‌شود و quote volume منفی به None تبدیل می‌شود.
- درس ۵: detector مستقیم، ترتیب صعودی و یکتایی timestampها و رابطهٔ open/close را کنترل می‌کند؛ دو باگ واقعی ابتدا با تست قرمز اثبات شدند و سپس اصلاح شدند.
- خط لولهٔ run_foundation اکنون پیش از هر تبدیل int()، نوع و حداقل مقادیر چهار پارامتر minimum_returns، volume_baseline_window، swing_left_bars و swing_right_bars را بررسی می‌کند؛ چهار حالت پارامتری برای جلوگیری از truncation بی‌صدا اضافه شد.
- تست‌های تازهٔ این دور: هفت تابع تست جدید با ده حالت اجرایی (شامل چهار حالت پارامتری خط لوله)؛ fixture قدیمی فقط برای سازگاری با قرارداد timestamp مثبت تغییر کرد.
- نتیجهٔ نهایی GitHub Actions: **65 passed in 0.13s**، Python 3.11.18، run 46196573243 روی commit e28544213111c2483d84fa241482e57904de29fb.
- مسیر اجرا: https://github.com/saeidroo/Sang/actions/runs/46196573243

این نتیجه فقط سه فایل تست مشخص‌شده در workflow را پوشش می‌دهد. هنوز اتصال end-to-end با Radar و UI، قرارداد واحد evidence، اعتبارسنجی دادهٔ زنده و آزمون خارج از نمونه اثبات نشده‌اند. هیچ score نهایی یا verdict معاملاتی فعال نشده و Radar دست‌نخورده باقی مانده است.


## گزارش ممیزی تکمیلی: فاصلهٔ کندل، ترتیب بازده و provenance نقدشوندگی — 2026-11-29

### اصلاحات اجرایی
- درس ۲/۱۵: وقتی interval مورد انتظار مشخص است، مدت هر کندل باید دقیقاً برابر آن باشد؛ close time کوتاه‌تر یا بلندتر رد می‌شود.
- درس ۵: detect_swings به interval صریح نیاز دارد؛ open timeها باید با فاصلهٔ دقیق interval بیایند و close time هر کندل هم دقیقاً یک interval بعد از open باشد. gap یا interval نامنظم مانع تولید سوئینگ می‌شود.
- درس ۳: analyze_return_risk به timestamp متناظر هر close نیاز دارد و زمان‌ها را از نظر مثبت بودن، تعداد و ترتیب اکیداً صعودی اعتبارسنجی می‌کند. run_foundation زمان‌های close کندل نرمال‌شده را به آن می‌دهد.
- درس ۴: spread/depth فقط با metadata شامل source، instrument identity، زمان snapshot و زمان دریافت و freshness معتبر قابل استفاده است. دادهٔ بدون provenance یا کهنه/آینده/متعلق به instrument دیگر None می‌شود.
- liquidity_provenance_status=validated به معنی اعتبارسنجی ساختاری metadata خوداظهاری است، نه اثبات رمزنگاری‌شدهٔ اصالت provider.
- تست یکپارچهٔ خط لوله بررسی می‌کند که timestamp و interval به درس‌های ۳ و ۵ برسند و gap باعث محاسبهٔ سوئینگ نشود.
- تست‌های جدید این دور 11 مورد/حالت افزوده‌اند؛ اجرای نهایی GitHub Actions: 76 passed in 0.18s، run 46196974770 روی commit کد/تست 2a4e8524f49f8c94186d37b7e9516d78dcebd304. لینک: https://github.com/saeidroo/Sang/actions/runs/46196974770

### اتصال Radar و UI
سورس کامل برنامهٔ V23.0.334 در ساختار فایل‌های متنی مخزن حاضر نیست. README مخزن نیز می‌گوید سورس کامل برنامه هنوز منتقل نشده؛ درخت فعلی فقط backend/learning، تست‌ها، اسناد و دو ZIP را نشان می‌دهد. بنابراین adapter واقعی Radar، sidecar candidate و UI در این مخزن قابل ردیابی و اثبات نیستند. این مورد باز و مسدود به دریافت/استخراج سورس کامل برنامه است؛ هیچ اتصال ساختگی یا ادعای تکمیل ثبت نمی‌شود.

این اجرا فقط سه فایل تست Genesis تعریف‌شده در workflow را اجرا می‌کند؛ اتصال واقعی Radar/UI، اصالت provider و دادهٔ زنده هنوز اثبات نشده‌اند.

## ثبت آخرین ممیزی درس‌های ۱ تا ۵

- درس ۱: timestamp و پارامترهای اعشاری/بولی در ماژول ریزساختار رد می‌شوند؛ خط لوله نیز دیگر با int() آن‌ها را truncate نمی‌کند.
- درس ۲: وابستگی به normalizer و هندسهٔ کندل بسته‌شده حفظ شده؛ تست‌های هندسه هنوز همهٔ حالت‌های مرزی پیشنهادی را پوشش نمی‌دهند.
- درس ۳: ترتیب timestampهای closes اجباری است؛ محدودیت CVaR تاریخی و عدم احتساب هزینه‌ها مستند باقی مانده است.
- درس ۴: دادهٔ نقدشوندگی فقط با metadata تازه و منطبق وارد می‌شود؛ اصالت رمزنگاری‌شدهٔ provider اثبات نشده است.
- درس ۵: interval یکنواخت و زمان تأیید pivot کنترل می‌شود؛ ساختار روند همچنان ساده و مبتنی بر دو swing high/low آخر است.
- آخرین اجرای واقعی GitHub Actions: **79 passed in 0.21s**، Python 3.11.18، run **46198687305**؛ لینک: https://github.com/saeidroo/Sang/actions/runs/46198687305
- commit تست اجراشده: 38c0eab52b619922f6236b26d639ed073a7c99dd؛ commit source pipeline: de0070400dd5da5f0765dee139a76c14ef8d518c.
- تست‌ها فقط سه فایل مشخص‌شده در workflow را اجرا می‌کنند؛ این عدد پوشش کامل برنامه، اتصال Radar/UI یا اعتبار دادهٔ زنده را اثبات نمی‌کند.


## آخرین اجرای ممیزی

اجرای مجموعهٔ سه‌فایلی GitHub Actions با Python 3.11.18: **84 passed in 0.20s**، run **46198777136**، روی commit نهایی تست **3fed1830dee548dcf7d8654366de8fd411e7fe2c** و HEAD فعلی main **0b5e7af6284b3962f592ead8c5175fd718b73734**. لینک: https://github.com/saeidroo/Sang/actions/runs/46198777136


## ادامهٔ ممیزی درس‌های ۱ تا ۵ — اصلاحات ثبت‌شده

- درس ۱: orderbook به `instrument_identity_key` منطبق نیاز دارد؛ batch معاملات باید با `trade_instrument_identity_key` معرفی شود. missing/mismatch موجب کنارگذاشتن evidence می‌شود. این تطبیق فقط metadata خوداظهاری را بررسی می‌کند و اصالت provider را اثبات نمی‌کند.
- درس ۱: محاسبهٔ depth و notional در برابر overflow محافظت شده؛ مقادیر غیرقابل نمایش به unavailable تبدیل می‌شوند.
- درس ۲: `analyze_candles` ورودی normalized را دفاعی بررسی می‌کند؛ نسبت درصدی غیرقابل نمایش null و در `invalid_numeric_fields` ثبت می‌شود.
- درس ۳: overflow نسبت قیمت رد می‌شود؛ drawdown با مسیر log-return محاسبه می‌شود؛ cumulative return خارج از محدوده null و هشدار دارد؛ CVaR از tail mass وزن‌دار با مشاهدهٔ مرزی کسری استفاده می‌کند.
- درس ۴: timestampهای زمان‌دار باید semantics یکنواخت و ترتیب افزایشی داشته باشند؛ دادهٔ فاقد timestamp با `time_order_verified=False` مشخص می‌شود. نسبت‌های غیرقابل نمایش null می‌شوند.
- درس ۴ و resampling: وضعیت partial منبع در خروجی resample حفظ می‌شود؛ bucket دارای overflow حذف و کیفیت آن ثبت می‌شود.
- درس ۵: قرارداد interval یکنواخت، بسته‌شدن confirmation bar و تفکیک pivot از زمان تأیید پابرجاست؛ BOS/CHoCH و ساختار چندتایم‌فریمی هنوز پیاده‌سازی نشده است.


## آخرین تأیید اجرایی ممیزی درس‌های ۱ تا ۵

GitHub Actions با Python 3.11.18: **108 passed in 0.22s**، run **46199559533**، لینک: https://github.com/saeidroo/Sang/actions/runs/46199559533

این اجرا سه فایل تست مشخص workflow را اجرا کرده است؛ به معنی تست کامل برنامه، اتصال Radar/UI، یا اصالت provider نیست.


## ثبت ممیزی نهایی درس‌های ۱ تا ۵ — ۲۹ نوامبر ۲۰۲۶

### اصلاحات و کنترل‌های تأییدشده

- درس ۱: هویت دفتر سفارش و batch معاملات باید با instrument canonical منطبق باشد؛ missing/mismatch موجب رد evidence می‌شود. محاسبات عمق/notional در برابر overflow محافظت شده‌اند.
- درس ۲: ورودی normalized و barها دفاعی اعتبارسنجی می‌شوند؛ نسبت درصدی خارج از محدودهٔ float به null تبدیل و در `invalid_numeric_fields` ثبت می‌شود.
- درس ۳: overflow/underflow و precision loss در نسبت بازده رد می‌شود؛ drawdown با log-return محاسبه می‌شود؛ cumulative return غیرقابل نمایش null و هشدار می‌گیرد؛ CVaR از tail mass با وزن‌دهی کسری استفاده می‌کند.
- درس ۴: timestampها و semantics زمانی یکدست و صعودی می‌مانند؛ normalized quality به volume lesson منتقل می‌شود؛ gap موجب `invalid_data/upstream_candle_gap` و partial بدون gap موجب حفظ وضعیت partial می‌شود.
- درس ۵: اعتبار interval و زمان تأیید pivot حفظ شده؛ طبقه‌بندی trend محدودیت‌های سادهٔ قبلی را دارد و BOS/CHoCH/MTF نیست.
- اتصال هویت به معنی تطبیق metadata caller است، نه امضای رمزنگاری‌شده یا اثبات اصالت provider.
- این اصلاحات هیچ تغییری در عضویت/ترتیب/رتبهٔ Radar، مدل ۱۳ ویژگی، سفارش واقعی یا امتیازدهی نهایی ایجاد نمی‌کنند.

### اجرای تأییدشده

GitHub Actions با Python 3.11.18: **113 passed in 0.29s**، run **46199772562**، commit تست `8f3dee254154393a15938f2822072c018fa254f0`. لینک: https://github.com/saeidroo/Sang/actions/runs/46199772562

این workflow سه فایل تست Genesis مشخص‌شده را اجرا می‌کند؛ این نتیجه، تست کامل تمام برنامه، دادهٔ زنده، اتصال Radar/UI یا اصالت provider را اثبات نمی‌کند.

### SHAهای سورس و تست تأییدشده در main

- `backend/learning/storm_genesis_market_structure.py`: `21aa801592adb137f5df4d9d7fbe08348de1a3c9`
- `backend/learning/storm_genesis_foundation.py`: `e6f53becfb5760bc3d478b84deb5aeb951aaa3c8`
- `tests/test_storm_genesis_market_structure.py`: `0d1c9fd203ff80a67a7e5f457c2d53dae7b0ecdb`
- `tests/test_storm_genesis_foundation.py`: `768dde2f19a7eba1dc69795eab5b69ae8a58035c`


## ادامهٔ ممیزی اجرایی درس‌های ۱ تا ۵ — ثبت اصلاحات جدید

- درس ۱: شناسه‌های instrument باید رشته‌های معتبر باشند؛ خط لوله برای liquidity provenance از همان canonical identity استفاده می‌کند. book/trade identity mismatch همچنان fail-closed است.
- درس ۲: هندسهٔ کندل حجم منفی، پنجره‌های زمانی هم‌پوشان و مدت ناسازگار را رد می‌کند؛ بازنمونه‌گیری ورودی normalized را از نظر schema، زمان، OHLC، volume، فیلدهای اختیاری، duplicate، overlap، interval و UTC/base alignment بررسی می‌کند.
- درس ۳: محاسبهٔ ریسک به interval مثبت نیاز دارد و فاصلهٔ timestampهای متوالی را دقیقاً برابر آن می‌سنجد. gap باعث توقف VaR/CVaR و volatility می‌شود. timestamp_spacing_verified، expected_interval_ms و cvar_tail_mass در خروجی موفق آشکارند.
- درس ۴: state ناشناختهٔ normalizer رد می‌شود؛ null شدن بازده قیمت به خطای مقایسه در محاسبهٔ divergence منجر نمی‌شود؛ کیفیت upstream و وضعیت partial/gap حفظ می‌شوند.
- درس ۵: قرارداد interval و زمان confirmation پابرجاست؛ طبقه‌بندی روند هنوز BOS/CHoCH یا MTF نیست.

### SHAهای اجرایی مبنای ثبت

- backend/learning/storm_genesis_market_structure.py: 379bddcecb64008f12c8d34d9551e10c4c6b4b9d
- backend/learning/storm_genesis_foundation.py: f64a737a4c5cc6402c43a3597f6f6d5005b8826e
- tests/test_storm_genesis_market_structure.py: 32dbe44d4098cf20fff167c8ca8c96819bda0778
- tests/test_storm_genesis_foundation.py: 04d19e606c997f031759e19c8c07bafa2c5ec256

### آخرین اجرای تأییدشده

GitHub Actions با Python 3.11.18: **131 passed in 0.30s**، run **46200509529**، commit تست ca3606178a923d099371741edb25bdf13e4cd124. لینک: https://github.com/saeidroo/Sang/actions/runs/46200509529


## وضعیت نهایی ممیزی کامل کدنویسی درس‌های ۱ تا ۵ — ۲۹ نوامبر ۲۰۲۶

### اجزای اجرایی

- درس ۱: `backend/learning/storm_genesis_market_structure.py` — هویت ابزار، validation دفتر سفارش، contract-aware quote notional، dedup شناسهٔ معامله و وضعیت fail-closed.
- درس‌های ۲ تا ۵ و خط لوله: `backend/learning/storm_genesis_foundation.py` — normalizer، هندسه، resampling امن، بازده/ریسک point-in-time، حجم/نقدشوندگی و swing confirmation.
- تست رگرسیون: `tests/test_storm_genesis_market_structure.py` و `tests/test_storm_genesis_foundation.py`; به‌علاوه تست context در workflow.

### آخرین اجرای تأییدشده

GitHub Actions با Python 3.11.18: **156 passed in 0.34s**، run **46240219050**، commit تست `1fa81d766999faa77e05a834fae12c64fdfa8d2d`. [مشاهدهٔ اجرای workflow](https://github.com/saeidroo/Sang/actions/runs/46240219050). این workflow سه فایل تست خودش را اجرا می‌کند؛ 156 تست به معنی تست کل برنامهٔ Android/TradingSignalAIPro، اتصال live به صرافی یا اتصال Radar/UI نیست.

### SHAهای سورس و تست که در main تأیید شده‌اند

- `backend/learning/storm_genesis_foundation.py`: `7a7a6500b8800519139aab60441b414bf412aada`
- `backend/learning/storm_genesis_market_structure.py`: `64d458141ad8dfd97b42e4af29206a37b84116e4`
- `tests/test_storm_genesis_foundation.py`: `8640c090cb664682126fca363d061ee5daf6668c`
- `tests/test_storm_genesis_market_structure.py`: `929c739e26b703f3030db5977f2650c6ed3904b4`

### مرزهای باقی‌مانده

- اصالت provider به‌صورت رمزنگاری‌شده اثبات نشده؛ هویت/زمان فعلی بر مبنای metadata دریافتی است.
- کد قابل مشاهده در این مخزن اتصال زندهٔ end-to-end از Radar تا UI برنامهٔ V23.0.334 را اثبات نمی‌کند؛ این موضوع تا دریافت/ممیزی سورس اصلی برنامه باز می‌ماند.
- مدل ۱۳ ویژگی پایه، Radar، عضویت/ترتیب/رتبهٔ نامزدها دست‌نخورده‌اند؛ امتیاز نهایی `score_1_to_10=null`، اجرا `SHADOW_ONLY` و سفارش واقعی خاموش باقی می‌مانند.
- درس ۵ هنوز BOS/CHoCH و MTF ندارد؛ درس ۳ هنوز هزینهٔ معامله، funding و slippage را مدل نمی‌کند.

## گزارش اجرایی تکمیل کد درس‌های ۶ تا ۱۰ — ۲۹ نوامبر ۲۰۲۶

### پیاده‌سازی
- فایل مشترک پنج درس به نسخه storm-genesis-context-v2 ارتقا یافت: backend/learning/storm_genesis_context.py.
- درس ۶: رژیم نوسان با SMA-ATR، realized volatility غیرسالانه، کنترل close timestamp، ترتیب زمانی و interval اختیاری.
- درس ۷: pivotهای یکتا با زمان تأیید، نواحی حمایت/مقاومت، کنترل ترتیب و فاصلهٔ کندل‌ها.
- درس ۸: جریان معاملات با aggressor صریح، freshness، deduplication شناسهٔ معامله، sequence gaps و اعتبارسنجی چندسطحی دفتر سفارش.
- درس ۹: funding و OI همراه واحد و زمان، تغییر OI فقط بین واحدهای یکسان، پاک‌سازی رویداد liquidation تکراری/متعارض و تطبیق اختیاری ابزار.
- درس ۱۰: breadth مقطعی با کنترل snapshot و نماد تکراری؛ BTC dominance بدون metadata کامل universe و market cap تمام اعضا null می‌ماند.
- runner همچنان read-only و SHADOW_ONLY است؛ تغییر عضویت/ترتیب/رتبهٔ Radar و سفارش واقعی غیرفعال‌اند؛ امتیاز نهایی null است.

### تست و نسخه‌ها
- منبع اجراشده: blob 9136d1aa5fe124082fea7a1f456c293e8103886c.
- تست اجراشده: blob d73e13bc97b18ca4a45ed4e0a6aea1746e19de18.
- commit تست: 8cd510d8d2b9509a731ce0abd8d9ca4f7584be71.
- GitHub Actions run 46240959361: 189 passed in 0.45s، Python 3.11؛ سه فایل تست Genesis مطابق workflow اجرا شدند.
- لینک اجرا: https://github.com/saeidroo/Sang/actions/runs/46240959361

این ۱۸۹ تست فقط سه فایل تست مشخص‌شده در workflow را پوشش می‌دهند و به معنی پوشش کامل برنامه، اتصال end-to-end به Radar/UI، دادهٔ زنده یا اعتبارسنجی آماری خارج از نمونه نیستند. اصالت provider با metadata ساختاری اثبات رمزنگاری‌شده نمی‌شود. محدودیت‌های هر درس در سند همان درس ثبت شده‌اند.

## گزارش اجرایی تکمیل درس‌های ۱۱ تا ۱۵ و معماری اجماع ۱۵ درس — ۲۹ نوامبر ۲۰۲۶

### فایل‌های اجرایی جدید
- `backend/learning/storm_genesis_advanced.py`: درس‌های ۱۱ تا ۱۵.
- `backend/learning/storm_genesis_consensus.py`: رجیستری حوزه‌ها، جمع‌آوری evidence، پوشش، تعارض و overlap؛ به‌علاوهٔ `run_full_genesis_evidence` برای اجرای ۱ تا ۱۵ از طریق سه runner.
- `tests/test_storm_genesis_advanced.py`: تست‌های درس‌های ۱۱ تا ۱۵.
- `tests/test_storm_genesis_consensus.py`: تست‌های هماهنگی همهٔ درس‌ها، کندل‌های روز قبل و عدم فعال‌سازی امتیاز.
- workflow اکنون پنج فایل تست Genesis را اجرا می‌کند: foundation، context، market_structure، advanced و consensus.

### نقش هماهنگ‌کنندهٔ نمره و تیک
- شواهد در حوزه‌های مستقل ثبت می‌شوند؛ lesson 12 لایهٔ ترکیب است و دوباره score نمی‌گیرد؛ lesson 15 quality gate است.
- event_id و evidence_id مشترک بین درس‌ها شناسایی می‌شود تا کندل، معامله یا liquidation چند بار شمرده نشود.
- آموزش الگوهای کندل روزهای قبل و مشاهدات واقعی کندل‌های روزانهٔ بسته‌شده هر دو ورودی اجباری هستند.
- تعارض، coverage ناکافی، زمان نامعتبر یا نبود provenance، خروجی را UNKNOWN نگه می‌دارد.
- امتیاز و رأی نهایی عمداً فعال نیست: `genesis_score=null`، `verdict=UNKNOWN`، `badge=neutral`. ارسال یک flag از caller این محدودیت را دور نمی‌زند.

### آخرین اجرای واقعی GitHub Actions
- Run: `46242038862` — https://github.com/saeidroo/Sang/actions/runs/46242038862
- نتیجهٔ قبلی: 218 passed in 0.49s، Python 3.11؛ پنج فایل تست Genesis.
- اجرای نهایی فعلی پس از کنترل‌های تکمیلی جریان سرمایه، liquidation provenance، همبستگی و بسته‌شدن کندل روزانه: **227 passed in 0.34s**، Python 3.11، GitHub Actions run `46242645550`؛ لینک: https://github.com/saeidroo/Sang/actions/runs/46242645550
- commit تست‌شده: `f58a71c1c563c0eb90f7026211a8f5548d031cc7`.
- workflow پنج فایل تست را اجرا می‌کند: foundation، context، market_structure، advanced و consensus.
- دروازهٔ lesson 15 فقط با status available، metadata زمانی معتبر، `evidence_gate=pass` و `interval_spacing_verified=True` باز می‌شود.
- شواهد تاریخی همبستگی و OI برای پنجره‌های گذشته حفظ می‌شوند، اما زمان دسترسی نباید پیش از زمان مشاهده/رخداد باشد؛ freshness روی آخرین مشاهده کنترل می‌شود.
- جریان سرمایه به پنجرهٔ `flow_window_ms` محدود است؛ event فاقد شناسه موجب partial می‌شود؛ liquidation cascade نیز source، instrument، event ID و coverage feed را کنترل می‌کند.
- کندل روزانه فقط زمانی usable است که `available_at_ms >= close_time_ms` و هر دو قبل از زمان تصمیم باشند.

### محدودیت‌های باقی‌مانده
- سورس واقعی برنامه برای استخراج و اتصال ماژول آموزش کندل‌های روزهای قبل هنوز در مخزن قابل مشاهده نیست؛ aggregator تا دریافت دادهٔ واقعی، این ورودی‌ها را الزامی و ناموجود می‌داند.
- منبع authenticity با metadata خوداظهاری رمزنگاری‌شده اثبات نمی‌شود.
- اتصال end-to-end به Radar و UI اصلی هنوز اثبات نشده؛ هیچ تغییر در membership/order/rank یا مدل پایهٔ ۱۳ ویژگی انجام نشده است.
- calibration، وزن‌ها، thresholdهای نهایی و walk-forward OOS هنوز اجرا نشده‌اند؛ بنابراین تیک سبز/قرمز و نمرهٔ ۱ تا ۱۰ در production فعال نیستند.
### اصلاح نهایی قرارداد دروازهٔ کیفیت
- `aggregate_genesis_evidence` دیگر status سطحی lesson 15 را کافی نمی‌داند؛ نتیجهٔ واقعی adapter باید `evidence_gate=pass` و interval verification داشته باشد.
- برای تمام درس‌ها، metadata `observed_at_ms` و `available_at_ms` باید به زمان تصمیم متصل و غیرآینده باشد؛ هیچ timestamp یا source ساختگی تولید نمی‌شود.
- آزمون صریح regression اضافه شد تا `status=available` بدون quality evidence، به‌تنهایی دروازه را باز نکند.
### آخرین hardening اجرایی پس از ۲۱۹ تست
- درس ۱۱: `available_at_ms` پیش از `timestamp_ms` رد می‌شود؛ اگر آخرین زوج مشترک باقی‌مانده stale باشد، وضعیت `stale_latest_observation` همراه reject diagnostics بازمی‌گردد.
- درس ۱۳: Capital Flow فقط در پنجرهٔ زمانی تعریف‌شده جمع می‌شود؛ event بدون ID وضعیت partial می‌دهد؛ دسترسی قبل از زمان رخداد و snapshot با دسترسی قبل از زمان خودش رد می‌شود.
- درس ۱۴: liquidation با event ID اجباری، source منطبق با feed، ابزار درست، unit درست و coverage کامل بررسی می‌شود؛ OI/نقدشوندگی خارج از lookback وارد فرضیهٔ cascade نمی‌شود.
- اجماع: کندل روزانه با available time قبل از close time رد می‌شود؛ score همچنان null و verdict برابر UNKNOWN است.

## گزارش اجرایی تکمیل درس‌های ۱۶ تا ۲۰ و هماهنگی نهایی ۱ تا ۲۰ — ۲۹ نوامبر ۲۰۲۶

### پیاده‌سازی کد
- درس ۱۶ — اخبار و رویدادهای کلان: backend/learning/storm_genesis_extended.py، تابع analyze_news_event_risk؛ زمان انتشار/دسترسی، event_id، گروه منبع، شدت، دارایی هدف، corroboration و فید ناقص کنترل می‌شوند. رویداد برنامه‌ریزی‌شده در آینده فقط در صورت انتشار و دسترسی پیش از زمان تصمیم قابل استفاده است.
- درس ۱۷ — احساسات جمعی و کیفیت منبع: تابع analyze_crowd_sentiment؛ median درون source group و سپس median بین گروه‌ها با وزن برابر، تازگی، تمرکز منبع، bot fraction و آستانه‌های صریح policy بررسی می‌شوند. تعداد نویسندگان بین providerها dedup رمزنگاری‌شده نیست.
- درس ۱۸ — عرضه و برنامهٔ توکن: تابع analyze_token_supply_schedule؛ unlock، vesting، emission و burn با واحد منطبق، پنجرهٔ lookback/lookahead، timestamp انتشار و available time پردازش می‌شوند. unlock اثبات فروش نیست.
- درس ۱۹ — هزینهٔ اجرای فرضی: تابع estimate_execution_cost؛ دفتر سفارش bid/ask، ترتیب سطوح، freshness اجباری، identity ابزار، عمق کامل مبلغ فرضی، slippage دوطرفه و کارمزد بررسی می‌شوند. سفارش ارسال نمی‌شود.
- درس ۲۰ — هماهنگ‌کنندهٔ نهایی: backend/learning/storm_genesis_consensus.py؛ aggregate_genesis_evidence و run_full_genesis_evidence اکنون درس‌های تحلیلی ۱ تا ۱۹ را در یک رجیستری و خروجی واحد هماهنگ می‌کنند. lesson 20 رأی یا score مستقل اضافه نمی‌کند.

### اتصال و جلوگیری از دوباره‌شماری
- runner جدید run_lessons_16_to_19 به run_full_genesis_evidence متصل شده است؛ خروجی چهار درس جدید به metadata wrapper و سپس consensus می‌رسد.
- رجیستری domain شامل event_risk، market_sentiment، token_supply و execution_cost شده است.
- event_id و evidence_id مشترک بین درس‌ها ثبت می‌شود؛ یک خبر، snapshot یا دادهٔ مشترک چند رأی مستقل نمی‌سازد.
- فقط stance درس‌های available و دارای زمان معتبر در summary تعارض domain استفاده می‌شود؛ دادهٔ invalid یا stale نمی‌تواند conflict جعلی بسازد.
- lesson 12 همچنان aggregation داخلی و lesson 15 همچنان quality gate است؛ lesson 20 نیز هماهنگ‌کننده است، نه رأی بیستم.
- آموزش الگوهای کندل روز قبل و مشاهدات واقعی کندل‌های روزانهٔ بسته‌شده همچنان هر دو اجباری‌اند.

### آخرین اجرای واقعی GitHub Actions
- Run: 46247144488 — https://github.com/saeidroo/Sang/actions/runs/46247144488
- نتیجه: **246 passed in 0.40s**، Python 3.11.18.
- commit تست‌شده: 6bcea3653ead504f4943bb346ea4348064c62aa9.
- workflow شش فایل تست را اجرا می‌کند: foundation، context، market_structure، advanced، consensus و extended.
- تست یکپارچه تأیید می‌کند که درس‌های ۱۶ تا ۱۹ با ورودی معتبر در lesson_statuses ظاهر می‌شوند و درس ۲۰ همان consensus واحد را بازمی‌گرداند.

### قرارداد نمره و تیک نهایی
این پیاده‌سازی ساختار لازم برای پوشش، domain summary، stance، source/time metadata، dedup، conflict و reason code را دارد؛ ولی وزن‌های نهایی و کالیبراسیون آماری خارج از نمونه هنوز فعال نشده‌اند. بنابراین حتی با دریافت شواهد هر ۱۹ درس:
- genesis_score = null
- verdict = UNKNOWN
- badge = neutral
- decision_readiness = BLOCKED_SCORING_NOT_CALIBRATED
- mode = SHADOW_ONLY
- سفارش واقعی خاموش است و Radar membership/order/rank تغییر نمی‌کند.

### محدودیت اتصال داده
این commit آداپترها و قراردادهای اجرایی را آماده کرده است؛ اتصال زندهٔ providerهای اخبار، شبکه‌های اجتماعی و supply schedule هنوز با منبع واقعی در V23.0.334 اثبات نشده است. payloadهای این درس‌ها باید از feedهای واقعی همراه source/time metadata پر شوند. همچنین اتصال واقعی آموزش کندل روز قبل و ماژول روزانهٔ برنامهٔ اصلی هنوز پیش‌نیاز بازشدن نهایی رأی است.

### موضوع درس‌های ۱۷ تا ۱۹
برای تکمیل دامنهٔ ۱۶ تا ۲۰ و جلوگیری از تکرار نقش درس‌های قبلی، حوزه‌های ۱۷ تا ۱۹ در این نسخه به‌ترتیب sentiment، token supply و execution-cost تعریف شدند. این عنوان‌ها در اسناد اجرایی فعلی ثبت شده‌اند؛ اگر برنامهٔ درسی قدیمیِ خارج از فایل‌های فعلی عنوان دیگری داشته، باید با همان مرجع اصلی تطبیق داده شود و نباید بی‌صدا جایگزین فرض شود.


## گزارش اجرایی تکمیل درس‌های ۲۱ تا ۲۵ و ارتقای هماهنگی ۱ تا ۲۵ — ۲۹ نوامبر ۲۰۲۶

این بخش آخرین وضعیت مستندات قبلی درس ۱۶ تا ۲۰ را به‌روزرسانی می‌کند: درس ۲۰ از «هماهنگ‌کنندهٔ نهایی» به checkpoint داخلیِ بدون رأی مستقل تبدیل شده و درس ۲۵ هماهنگ‌کنندهٔ نهایی نسخهٔ جدید است.

### کد اجرایی درس‌های ۲۱ تا ۲۴
- درس ۲۱ — ساختار چندتایم‌فریمی، BOS/CHoCH: backend/learning/storm_genesis_research.py، تابع analyze_multi_timeframe_structure. کندل‌های بسته و interval یکنواخت، تأیید pivot با right_bars، منبع/زمان و هم‌سویی تمام تایم‌فریم‌ها کنترل می‌شود. یک تایم‌فریم neutral به‌عنوان تأیید bullish/bearish شمرده نمی‌شود.
- درس ۲۲ — سلامت بین‌صرافی: تابع analyze_cross_venue_integrity. یکسانی instrument/quote، تعداد venue، freshness، time skew، mid dispersion، spread و mark/index deviation کنترل می‌شوند. دادهٔ ناقص یا ردشده stance معتبر نمی‌دهد.
- درس ۲۳ — فعالیت شبکهٔ on-chain: تابع analyze_onchain_network_activity. metricهای موردنیاز، unit، asset/chain، periodهای پیوسته، observation ID، زمان پایان و available time کنترل می‌شوند. این درس جریان صرافی یا هویت wallet را ادعا نمی‌کند.
- درس ۲۴ — برچسب‌گذاری پیامد تاریخی و walk-forward: تابع evaluate_walk_forward_outcomes. بازده خالص پس از total_cost_bps، برچسب مثبت/منفی/خنثی، تقسیم chronological، purge نمونه‌های train با outcome_available_at_ms بعد از مرز OOS منهای embargo، و پوشش هر دو کلاس OOS بررسی می‌شود. این تابع مدل را fit یا score را کالیبره نمی‌کند.

### تغییر نقش درس‌های ۲۰ و ۲۵
- درس ۲۰ اکنون checkpoint داخلی روی وضعیت درس‌های ۱ تا ۱۹ است؛ فیلد مستقل و صریح آن independent_vote=False است. در محاسبهٔ supports/contradicts رأی مستقل ندارد.
- درس ۲۵ هماهنگ‌کنندهٔ نهایی است: همهٔ ۲۴ ورودی را جمع می‌کند، پوشش domain، timestamp، source، evidence/event overlap، تعارض و gateهای درس ۱۵ و ۲۴ را کنترل می‌کند.
- alias قدیمی lesson_20_final_coordination برای سازگاری با مصرف‌کنندگان قدیمی حفظ شده، اما خروجی canonical جدید lesson_25_final_coordination است.
- تعداد ورودی‌های لازم برای هماهنگی ۲۴ است؛ lesson 20 یک checkpoint غیررأی‌دهنده است و lesson 25 نیز رأی مستقل محسوب نمی‌شود.

### تست و تأیید
- GitHub Actions Run: 46248409210 — https://github.com/saeidroo/Sang/actions/runs/46248409210
- نتیجه: **266 passed in 0.44s**، Python 3.11.18.
- commit تست‌شده: fb2e381286bca0437f84a3d2dc5863e8bcf2b727.
- workflow اکنون هفت فایل تست اجرا می‌کند: foundation، context، market_structure، advanced، consensus، extended و research.
- تست یکپارچه بررسی می‌کند درس‌های ۲۱ تا ۲۴ به lesson_statuses وارد شوند، lesson 20 بدون رأی مستقل ثبت شود و lesson 25 همان consensus نهایی را ارائه دهد.

### ساختار نمره و تیک پس از درس ۲۵
ساختار پوشش ۲۴ ورودی، تجمیع حوزه‌ها، حذف دوباره‌شماری، stance، conflict، quality gate، previous-day candle gate و walk-forward validation gate موجود است. اما نمره و تیک نهایی همچنان فعال نشده‌اند:
- genesis_score = null
- verdict = UNKNOWN
- badge = neutral
- decision_readiness = BLOCKED_SCORING_NOT_CALIBRATED
- mode = SHADOW_ONLY
- calibration_activated = False

درس ۲۴ فقط اعتبار ساختاری نمونه‌های تاریخی و جداسازی زمانی را بررسی می‌کند؛ برای کالیبراسیون score به‌تنهایی کافی نیست. metadata کنترل survivorship در این نسخه اظهارشده توسط caller است، نه ممیزی مستقل بیرونی. اتصال واقعی providerهای جدید، دادهٔ واقعی کندل روز قبل و سورس برنامهٔ V23.0.334 هنوز باید جداگانه اثبات شوند.

### ایمنی و محدودیت اتصال
هیچ تغییری در Radar membership/order/rank، تعداد نامزدها یا مدل پایهٔ ۱۳ ویژگی انجام نشده است. هیچ سفارش واقعی ایجاد یا ارسال نمی‌شود. runner همچنان read-only و SHADOW_ONLY است.


## ثبت درس‌های ۲۶ تا ۳۰ — ۲۹ نوامبر ۲۰۲۶

| درس | موضوع | تابع | وضعیت کد |
|---:|---|---|---|
| ۲۶ | اتصال دانش الگوهای کندل روز قبل به کندل‌های واقعی بسته‌شده | `evaluate_previous_day_candle_learning` | کد و تست مستقل؛ سودآوری الگو استنباط نمی‌شود |
| ۲۷ | ماندگاری/خوشه‌بندی نوسان | `analyze_volatility_clustering` | خودهمبستگی بازده قدرمطلق؛ بدون forecast |
| ۲۸ | قدرت نسبی مقطعی گروه همتا | `analyze_cross_sectional_strength` | snapshot مشترک و کنترل survivorship الزامی |
| ۲۹ | تمرکز مواجهه و ریسک bucketها | `analyze_candidate_exposure_risk` | وزن bucket و HHI؛ بدون اجرای سفارش |
| ۳۰ | ممیزی هماهنگی درس‌های ۱ تا ۲۹ | `coordinate_lessons_1_to_29` | هماهنگ‌کنندهٔ غیررأی‌دهنده؛ UNKNOWN و SHADOW_ONLY |

### اتصال موتور
- `run_full_genesis_evidence` اکنون خروجی درس‌های ۲۶ تا ۲۹ را به تجمیع درس ۲۵ می‌دهد و سپس درس ۳۰ را برای ممیزی یکپارچگی اجرا می‌کند.
- درس ۲۵ تجمیع‌کننده و درس ۳۰ ممیز نهایی است؛ هیچ‌کدام رأی مستقل نیستند.
- شمار درس‌های تحلیلی موردنیاز در aggregate برابر ۲۸ است (درس ۲۰ checkpoint و درس ۲۵ coordinator رأی تحلیلی مستقل ندارند).
- درس ۲۶ علاوه بر دروازهٔ قبلی کندل، باید آموزش ruleها و دادهٔ روزانهٔ بسته‌شده را با منشأ و timestamp معتبر ببیند.
- هر نقص یا تداخل evidence/event، امتیاز را null و verdict را UNKNOWN نگه می‌دارد.

### فایل‌ها
- `backend/learning/storm_genesis_market_dynamics.py`
- `backend/learning/storm_genesis_consensus.py`
- `tests/test_storm_genesis_market_dynamics.py`
- `tests/test_storm_genesis_consensus.py`
- `.github/workflows/storm-genesis-tests.yml`

تست GitHub Actions پس از commitهای کد/تست باید اجرا و نتیجهٔ واقعی آن ثبت شود؛ تا پیش از مشاهدهٔ run موفق، وضعیت CI را «تأییدشده» اعلام نمی‌کنیم.


## ثبت درس‌های ۳۱ تا ۳۵ — ۲۹ نوامبر ۲۰۲۶

| درس | موضوع | تابع اجرایی | خروجی/محدودیت |
|---:|---|---|---|
| ۳۱ | ارزش حراج و VWAP حجمی | `analyze_auction_value` | هم‌راستایی قیمت بسته‌شده با سمت نامزد |
| ۳۲ | ریسک دنبالهٔ نزولی | `analyze_downside_tail_risk` | VaR و ES تاریخی؛ بدون forecast |
| ۳۳ | سلامت peg استیبل‌کوین | `analyze_stablecoin_peg_integrity` | انحراف و پراکندگی قیمت چندمنبعی |
| ۳۴ | سلامت عملیاتی venue | `analyze_venue_operational_health` | heartbeat، sequence gap و پیام ردشده |
| ۳۵ | رأی اجماعی متوازن ۱ تا ۳۴ | `coordinate_lessons_1_to_34` | یک رأی برای هر دامنه؛ غیررأی‌دهنده |

### اتصال موتور
- `run_full_genesis_evidence` اکنون درس‌های ۳۱ تا ۳۴ را اجرا و خروجی‌های درس‌های ۱ تا ۳۰ را به هماهنگ‌کنندهٔ ۳۵ تحویل می‌دهد.
- درس ۳۵ تضاد داخل دامنه و تضاد بین دامنه‌ها را جداگانه تشخیص می‌دهد.
- رأی فقط وقتی `vote_ready=true` می‌شود که پوشش کامل درس‌ها، زمان معتبر، هماهنگی درس ۲۵، عبور ممیزی درس ۳۰، حداقل سه دامنهٔ جهت‌دار و نبود تداخل evidence/event برقرار باشد.
- رأی `SUPPORTS_EVIDENCE` یا `CONTRADICTS_EVIDENCE` مجوز معامله نیست؛ `genesis_score=null` و `verdict=UNKNOWN` باقی می‌مانند.

### فایل‌های جدید
- `backend/learning/storm_genesis_lessons_31_35.py`
- `tests/test_storm_genesis_lessons_31_35.py`
- `docs/storm_genesis/LESSON_31_AUCTION_VALUE_VWAP_FA.md`
- `docs/storm_genesis/LESSON_32_DOWNSIDE_TAIL_RISK_FA.md`
- `docs/storm_genesis/LESSON_33_STABLECOIN_PEG_INTEGRITY_FA.md`
- `docs/storm_genesis/LESSON_34_VENUE_OPERATIONAL_HEALTH_FA.md`
- `docs/storm_genesis/LESSON_35_DOMAIN_BALANCED_CONSENSUS_FA.md`

تست CI باید پس از تغییرات کد/تست اجرا شود؛ تا مشاهدهٔ run موفق، تأیید CI اعلام نمی‌شود.


### نتیجهٔ بازبینی و تست درس‌های ۳۱ تا ۳۵
- کدهای درس‌های ۳۱ تا ۳۴ و هماهنگ‌کنندهٔ ۳۵ به مسیر `run_full_genesis_evidence` وصل شدند.
- تست یکپارچگی ثابت می‌کند خروجی درس ۳۵ از مسیر اصلی اجرا می‌شود و نبود ورودی واقعی باعث رأی آماده/فعال نمی‌شود.
- دروازهٔ رأی ۳۵ اکنون پوشش واقعی درس ۲۵ (۲۸ ورودی تحلیلی)، عبور ممیزی درس ۳۰، timestamp معتبر، نبود هم‌پوشانی و حداقل سه دامنهٔ جهت‌دار را کنترل می‌کند.
- تضاد داخل یک دامنه و تضاد بین دامنه‌ها هر دو `vote_ready=false` می‌سازند.
- اصلاح نهایی تست‌های زمانی و گیت درس ۲۵ در commit کد/تست `a83216e71c6c2af5bb39e281f74b912a23693ff3` ثبت شد.
- GitHub Actions run `46255133674`: **284 passed in 0.48s**؛ نتیجهٔ job: success.
- [گزارش اجرای CI](https://github.com/saeidroo/Sang/actions/runs/46255133674)

### محدودیت پذیرش
رأی `SUPPORTS_EVIDENCE` یا `CONTRADICTS_EVIDENCE` فقط جهت شواهد را نشان می‌دهد. حتی با `vote_ready=true`، این رأی به معنی تیک معامله نیست و `genesis_score=null`، `verdict=UNKNOWN` و `SHADOW_ONLY` حفظ می‌شوند. اتصال feedهای واقعی V23.0.334 و آزمون end-to-end آن‌ها هنوز جداگانه لازم است.


### تأیید نهایی گیت رأی درس ۳۵
- گیت رأی نهایی علاوه بر پوشش ۲۸ ورودی درس ۲۵، عبور مستقل درس ۱۵، درس ۲۴، آموزش/مشاهدهٔ کندل روز قبل، گیت درس ۲۶، نبود تداخل شواهد و نبود تعارض داخلی را الزام می‌کند.
- timestamp تجمیعی درس‌های ۳۲ تا ۳۴ نباید پیش از دسترسی واقعی مشاهدات باشد.
- تست منفی اختصاصی ثابت می‌کند شکست walk-forward در درس ۲۵، رأی نهایی را مسدود می‌کند.
- GitHub Actions run `46255256789`: **285 passed in 0.51s**؛ job موفق.
- [مشاهدهٔ اجرای نهایی تست‌ها](https://github.com/saeidroo/Sang/actions/runs/46255256789)
- commit نهایی کد/تست: `ffc5593ce21feedaa3c137937d9a72bcc17027b8`.


## درس‌های ۳۶ تا ۴۰ — توسعهٔ موتور و هماهنگی نهایی

### درس‌های تحلیلی
- **۳۶ — فشار Funding قراردادهای دائمی:** نرخ مشاهده‌شده از چند منبع/venue؛ اثر هزینه با توجه به سمت نامزد (Long/Short) محاسبه می‌شود. نرخ Funding به‌تنهایی سیگنال جهت قیمت نیست.
- **۳۷ — سطح نوسان ضمنی اختیار معامله:** جفت call/put نزدیک delta 25 و چند سررسید؛ skew و وارونگی سررسید گزارش می‌شود. این درس پیش‌بینی جهت قیمت تولید نمی‌کند.
- **۳۸ — تاب‌آوری نقدشوندگی:** عمق پیش از شوک در برابر عمق بازیافته و زمان بازیابی؛ هر شوک باید event_id یکتا داشته باشد.
- **۳۹ — انحراف مبنای نقدی/دائمی:** اختلاف قیمت قرارداد دائمی و بازار نقدی به basis bps، با هویت دارایی و چند venue مستقل.

### درس ۴۰ — هماهنگ‌کنندهٔ نهایی ۱ تا ۳۹
- درس ۴۰ تمام شناسه‌های ۱ تا ۳۹ را کنترل می‌کند؛ درس‌های ۲۰، ۲۵، ۳۰، ۳۵ فقط checkpoint/coordinator هستند و رأی مستقل نمی‌دهند.
- خروجی consensus_vote فقط هم‌راستایی شواهد است؛ نه تأیید معامله و نه احتمال سود.
- vote_ready به کامل بودن همهٔ درس‌ها، زمان معتبر، آماده بودن درس ۳۵، نبود تداخل شواهد و حداقل دامنه‌های جهت‌دار نیاز دارد.
- genesis_score همواره null، verdict=UNKNOWN، real_orders_enabled=false و همهٔ پرچم‌های تغییر Radar خاموش باقی می‌مانند.

### اتصال و محدودیت اثبات
- ورودی جدید خط لوله: lessons_36_to_40_payload با کلیدهای funding_observations/funding_policy، options_observations/options_policy، liquidity_shocks/resilience_policy و basis_observations/basis_policy.
- run_full_genesis_evidence اکنون نتایج واقعی درس‌های ۱ تا ۳۵ را به درس ۴۰ می‌دهد و خروجی درس‌های ۳۶ تا ۴۰ را جداگانه برمی‌گرداند.
- نبود ورودی واقعی باعث invalid_request یا partial می‌شود؛ هیچ feed یا timestamp ساختگی تولید نمی‌شود.
- تست مستقل جدید: tests/test_storm_genesis_lessons_36_40.py. نتیجهٔ CI پس از اجرای workflow باید ثبت شود؛ تا قبل از آن این تغییرات «کد ثبت‌شده، تست نهایی در انتظار» محسوب می‌شوند.

## ممیزی قرارداد provenance درس‌های ۱ تا ۴۰ — ۲۹ نوامبر ۲۰۲۶

### اصلاحات کد و رفتار fail-closed

- هر wrapper که هم‌زمان `status` بیرونی و `result.status` داخلی دارد، در صورت اختلاف به `invalid_data` تبدیل می‌شود؛ هیچ‌کدام بی‌صدا بر دیگری اولویت نمی‌گیرد.
- اگر wrapper و نتیجهٔ داخلی هر دو `observed_at_ms` یا `available_at_ms` داشته باشند و مقدارها متفاوت باشند، timestamp آن درس نامعتبر است و هماهنگ‌کننده abstain می‌کند.
- شناسه‌های `source_id/source_ids`، `evidence_ids` و `event_ids` از wrapper و نتیجهٔ داخلی با هم ادغام می‌شوند؛ آرایهٔ خالی بیرونی دیگر شناسه‌های واقعی موجود در نتیجهٔ داخلی را پنهان نمی‌کند.
- درس‌های ۳۵ و ۴۰ اکنون `provenance_by_lesson` را برای هر درس شامل source IDs، زمان مشاهده، زمان دسترس‌پذیری، evidence IDs و event IDs منتشر می‌کنند.
- نبود source identity برای حتی یک درس، کامل بودن هماهنگ‌کنندهٔ ۳۵/۴۰ را رد می‌کند؛ خروجی `lessons_without_source_identity` دقیقاً شمارهٔ درس‌های فاقد منشأ را نشان می‌دهد.
- برای درس ۳۵ فقط شناسهٔ داخلی صریح `storm_genesis_lesson_35_coordinator` به‌عنوان منشأ خود هماهنگ‌کننده ثبت می‌شود؛ این شناسه جای source ID داده‌های بازار درس‌های ۳۱ تا ۳۴ را نمی‌گیرد.
- در سورس فعلی، ماژول‌های درس‌های ۱ تا ۵ و ۶ تا ۱۰ هیچ `source_id` تولید نمی‌کنند؛ در ماژول درس‌های ۱۱ تا ۱۵ نیز فقط درس ۱۵ مسیر صریح `source_id` دارد. بنابراین برای درس‌های ۱ تا ۱۴، caller باید metadata واقعی را از طریق `lesson_evidence_metadata` تأمین کند؛ این الزام فقط source ID نیست و شامل observed/available timestamps، evidence IDs و event IDs نیز می‌شود، چون همهٔ این شناسه‌ها در خروجی استاندارد این درس‌ها حاضر نیستند. این metadata نباید حدس زده یا با نام درس جایگزین شود.
- شکل ورودی metadata برای هر درس:
  ```python
  "lesson_evidence_metadata": {
      "1": {
          "source_id": "actual-provider-id",
          "source_ids": ["actual-provider-id"],
          "observed_at_ms": 1800000000000,
          "available_at_ms": 1800000000010,
          "evidence_ids": ["provider-record-id"],
          "event_ids": ["market-event-id"]
      }
  }
  ```
  مقادیر نمونه فقط ساختار را نشان می‌دهند؛ در اجرای واقعی باید شناسه‌ها و timestampهای واقعی feed وارد شوند.
- این کنترل‌ها فقط کیفیت و قابلیت ممیزی provenance را می‌سنجند؛ اصالت رمزنگاری‌شدهٔ provider را اثبات نمی‌کنند.

### کد کلیدی اعتبارسنجی

```python
status_conflict = (
    result is not raw
    and outer_status is not None
    and inner_status is not None
    and outer_status != inner_status
)
time_conflict = (
    (raw_observed is not None and result_observed is not None
     and raw_observed != result_observed)
    or (raw_available is not None and result_available is not None
        and raw_available != result_available)
)
time_ok = (
    not status_conflict and not time_conflict
    and observed is not None and available is not None
    and observed <= now and available <= now
)
```

### محدودیت اثبات

- تست‌های واحد و تست pipeline ساختگی، عبور metadata از wrapperهای داخلی تا Lesson40 را کنترل می‌کنند؛ هنوز دادهٔ واقعی V23.0.334، feed زنده و end-to-end عملیاتی وارد این اجرا نشده است.
- source identity یک metadata قابل ممیزی است، نه امضای رمزنگاری‌شده یا گواهی اصالت provider.
- Genesis همچنان `SHADOW_ONLY` است؛ `genesis_score=null`، `verdict=UNKNOWN`، بدون تأیید/رد معامله، بدون سفارش واقعی و بدون تغییر Radar.
- خروجی خود هماهنگ‌کنندهٔ درس ۴۰ نیز با شناسهٔ داخلی صریح `storm_genesis_lesson_40_coordinator` ثبت می‌شود؛ این شناسه فقط هویت artifact هماهنگ‌کننده است و منبع دادهٔ بازار محسوب نمی‌شود.

### نتیجهٔ اجرای این ممیزی

- GitHub Actions workflow: `Storm Genesis Tests`
- نتیجه: **303 passed in 0.52s**
- Run: `46262850295`
- Commit تأییدشدهٔ کد و تست: `c1b88993d208d8f22bc737169d188d0c2adba29a`
- این تست‌ها صحت منطق fail-closed و انتقال metadata در pipeline شبیه‌سازی‌شده را تأیید می‌کنند؛ دادهٔ واقعی V23.0.334 یا feed زنده در آن‌ها استفاده نشده است.

### اصلاح تکمیلی قرارداد زمان در لایهٔ Aggregator

- یک مورد ظریف پیدا شد: اگر wrapper فیلد `observed_at_ms` یا `available_at_ms` را صریحاً با مقدار `null` ارسال می‌کرد، مقدار معتبر داخل `result` با وجود موجود بودن نادیده گرفته می‌شد.
- اکنون مقدار بیرونی فقط وقتی استفاده می‌شود که واقعاً مقدار داشته باشد؛ در غیر این صورت از نتیجهٔ داخلی استفاده می‌شود.
- اگر هر دو لایه مقدار غیرتهی داشته باشند و اختلاف کنند، همچنان `time_valid=False` می‌شود و شواهد معتبر تلقی نمی‌شوند.
- خروجی `lesson_statuses` اکنون زمان مشاهده و دسترس‌پذیری نرمال‌شده را نیز برای هر درس نشان می‌دهد تا ممیزی قابل ردیابی باشد.

کد نهایی:

```python
as_of_raw = wrapper.get("observed_at_ms")
if as_of_raw is None:
    as_of_raw = result.get("observed_at_ms")

available_raw = wrapper.get("available_at_ms")
if available_raw is None:
    available_raw = result.get("available_at_ms")

as_of = _positive_int(as_of_raw)
available = _positive_int(available_raw)
```

تست GitHub Actions پس از این اصلاح: **304 passed in 0.55s** — run `46263486414`.

### الزام شناسهٔ مستقل Evidence برای هر درس

در ادامهٔ ممیزی قرارداد داده مشخص شد که وجود Source ID به‌تنهایی کافی نیست؛ یک منبع می‌تواند چندین مشاهدهٔ متفاوت داشته باشد. بنابراین هماهنگ‌کننده‌های ۳۵ و ۴۰ اکنون علاوه بر Source ID، برای هر درس حداقل یک `evidence_id` مستقل نیز الزامی می‌دانند.

- نبود Evidence ID برای هر درس، فهرست `lessons_without_evidence_identity` را تکمیل می‌کند.
- در این حالت `LESSON_EVIDENCE_IDENTITY_MISSING` اضافه می‌شود و رأی هماهنگ‌کننده `ABSTAIN` خواهد بود.
- شناسه‌های Event برای داده‌های رویدادمحور لازم‌اند و برای همهٔ خانواده‌های داده اجباری نیستند؛ اما اگر ارائه شوند، در کنترل هم‌پوشانی و جلوگیری از دوباره‌شماری استفاده می‌شوند.
- درس‌های ۳۵ و ۴۰ برای خروجی داخلی خودشان شناسهٔ مستقل `lesson35:aggregate` و `lesson40:final-audit` ثبت می‌کنند. این شناسه‌ها دادهٔ بازار نیستند و فقط خروجی ممیزی داخلی را مشخص می‌کنند.
- در درس‌های ۱ تا ۱۴، اگر خروجی تحلیلی شناسهٔ رکورد نسازد، باید شناسهٔ واقعی Evidence از caller تأمین شود. در برخی تحلیلگرهای رویداد/بازار (از جمله ۳۱ تا ۳۴ و ۳۶ تا ۳۹) در نبود شناسهٔ رکورد، شناسهٔ مشتق‌شده از source + زمان/کلید یکتای مشاهده ساخته می‌شود. شناسهٔ مشتق‌شده برای ردیابی و deduplication است؛ امضای provider یا مدرک رمزنگاری‌شدهٔ اصالت داده نیست.
- `event_ids` برای درس‌های رویدادمحور لازم است؛ برای داده‌های قیمت، ریسک یا سطح اختیار که ذاتاً event نیستند، خالی بودن آن مجاز است.
- درس ۱۵ در خروجی فعلی Evidence ID مستقل تولید نمی‌کند؛ بنابراین برای آماده‌شدن زنجیره باید شناسهٔ واقعی رکوردهای ورودی آن از طریق `lesson_evidence_metadata` تأمین شود.

تست نهایی این تغییرات در GitHub Actions: **307 passed in 0.67s** — run `46263731601`.


## درس‌های ۴۱ تا ۴۵ — توسعهٔ بعدی موتور شواهد

| درس | موضوع | تابع | خروجی و محدودیت |
|---:|---|---|---|
| ۴۱ | فشار لیکوییدیشن اجباری | `analyze_liquidation_pressure` | جمع notional لیکوییدیشن Long/Short با event یکتا و چند venue؛ فقط فشار مشاهده‌شده، نه پیش‌بینی cascade |
| ۴۲ | رژیم تغییر Open Interest | `analyze_open_interest_regime` | تغییر درصدی OI چندمنبعی؛ صرفاً expanding/contracting/stable و بدون رأی جهت‌دار |
| ۴۳ | عدم‌تعادل پایدار دفتر سفارش | `analyze_order_book_pressure` | میانهٔ عدم‌تعادل عمق bid/ask در snapshotهای مستقل؛ مجزا از بازیابی عمق درس ۳۸ |
| ۴۴ | جریان معاملات تهاجمی | `analyze_aggressor_flow` | عدم‌تعادل notional معاملات taker buy/sell با trade ID یکتا |
| ۴۵ | ممیزی نهایی ۱ تا ۴۴ | `coordinate_lessons_1_to_44` | ممیزی پوشش، زمان، Source/Evidence ID، هم‌پوشانی و آمادگی درس ۴۰؛ بدون رأی مستقل |

### قرارداد داده و اتصال
- ورودی خط لولهٔ جدید: `lessons_41_to_45_payload`.
- کلیدهای داده: `liquidation_events/liquidation_policy`، `open_interest_snapshots/open_interest_policy`، `order_book_snapshots/order_book_policy` و `aggressor_trades/aggressor_flow_policy`.
- هر مشاهده باید instrument، source، timestamp و available time معتبر داشته باشد؛ eventهای لیکوییدیشن و tradeهای تهاجمی باید شناسهٔ یکتا داشته باشند.
- Lesson 42 عمداً رأی جهت‌دار نمی‌دهد؛ افزایش OI به‌تنهایی جهت قیمت را تعیین نمی‌کند.
- Lesson 43 از snapshotهای عمق استفاده می‌کند و ادعای بازیابی بعد از شوک ندارد؛ آن سنجش متعلق به درس ۳۸ است.
- Lesson 45 فقط وقتی audit_ready می‌شود که درس‌های ۱ تا ۴۴ حاضر، available، دارای زمان و شناسهٔ منشأ/evidence، بدون هم‌پوشانی باشند و Lesson 40 آماده باشد.
- نبود دادهٔ واقعی باعث invalid_request/partial و بسته‌ماندن ممیزی می‌شود؛ داده یا شناسهٔ provider ساختگی تولید نمی‌شود.

### محدودیت ایمنی
Genesis همچنان `SHADOW_ONLY` و read-only است. Lesson 45 رأی معامله تولید نمی‌کند؛ `genesis_score=null`، `verdict=UNKNOWN`، سفارش واقعی خاموش و Radar بدون تغییر باقی می‌ماند. تست واحد و pipeline شبیه‌سازی‌شده، جای feed واقعی V23.0.334 و آزمون end-to-end را نمی‌گیرد.


## درس‌های ۴۶ تا ۵۰ — لایهٔ جدید شواهد و ممیزی نهایی

| درس | موضوع | تابع | قرارداد و مرزبندی |
|---:|---|---|---|
| ۴۶ | شوک نوسان تحقق‌یافته | `analyze_realized_volatility_shock` | مقایسهٔ انحراف معیار بازده لگاریتمی کندل‌های بسته‌شدهٔ اخیر با پنجرهٔ مبنا؛ بدون پیش‌بینی جهت |
| ۴۷ | پراکندگی Funding بین صرافی‌ها | `analyze_funding_dispersion` | دامنهٔ اختلاف نرخ funding در venueهای مستقل و هم‌دوره؛ مکمل درس ۳۶ و بدون رأی جهت‌دار |
| ۴۸ | نسبت فشار لیکوییدیشن به Open Interest | `analyze_liquidation_oi_stress` | شاخص مشتق‌شده از خروجی درس‌های ۴۱ و ۴۲؛ رأی مستقل یا مشاهدهٔ بازار جدید نیست |
| ۴۹ | پراکندگی عمق دفتر سفارش بین venueها | `analyze_cross_venue_depth_fragmentation` | ضریب تغییرات عمق کل bid+ask بین صرافی‌ها؛ مجزا از عدم‌تعادل جهت‌دار درس ۴۳ و بازیابی درس ۳۸ |
| ۵۰ | ممیزی نهایی درس‌های ۱ تا ۴۹ | `coordinate_lessons_1_to_49` | کنترل وضعیت، زمان، منشأ، شناسهٔ evidence، هم‌پوشانی و آمادگی ممیزی درس ۴۵؛ بدون رأی |

### قرارداد ورودی و اتصال
- ورودی خط لوله: `lessons_46_to_50_payload`.
- درس ۴۶: `closed_bars` و `volatility_policy`؛ هر کندل باید `is_closed=True`، زمان بسته‌شدن و زمان دسترس‌پذیری معتبر داشته باشد.
- درس ۴۷: `funding_observations` و `funding_dispersion_policy`؛ نرخ‌ها باید برای یک instrument و یک دورهٔ funding قابل‌مقایسه باشند.
- درس ۴۸ دادهٔ مستقل دریافت نمی‌کند؛ خروجی واقعی درس‌های ۴۱ و ۴۲ را مصرف می‌کند. evidence مشتق‌شدهٔ آن به‌عنوان مشاهدهٔ دوم بازار شمرده نمی‌شود.
- درس ۴۹: `venue_depth_snapshots` و `depth_fragmentation_policy`؛ هر venue فقط یک snapshot در ورودی دارد.
- درس ۵۰ فقط با تکمیل درس‌های ۱ تا ۴۹، زمان‌های معتبر، شناسه‌های منشأ/evidence، نبود هم‌پوشانی حل‌نشده و `lesson45.audit_ready=True` آماده می‌شود.
- دادهٔ ناقص، تکراری، باز، آینده‌دار یا نامعتبر باعث بسته‌ماندن مسیر می‌شود؛ هیچ دادهٔ provider یا شناسهٔ ساختگی برای رفع کمبود تولید نمی‌شود.

### محدودیت ایمنی و معنای تست
این پنج درس همچنان `SHADOW_ONLY` و read-only هستند. درس‌های ۴۶، ۴۷ و ۴۹ شواهد زمینه‌ای غیرجهت‌دار تولید می‌کنند؛ درس ۴۸ صرفاً مشتق‌شده و درس ۵۰ صرفاً هماهنگ‌کننده است. `genesis_score=null`، `verdict=UNKNOWN`، سفارش واقعی غیرفعال و Radar بدون تغییر می‌ماند. تست‌های مصنوعی فقط منطق قراردادها را بررسی می‌کنند و جای دادهٔ واقعی V23.0.334 یا آزمون end-to-end را نمی‌گیرند.


## اصلاح ممیزی کیفیت زمانی درس‌های ۴۶ تا ۴۹ — ۲۹ نوامبر ۲۰۲۶

- درس ۴۶: ترکیب کندل‌های چند منبع در یک سری زمانی واحد ممنوع شد؛ تا زمان تعریف reconciliation مستقل، باید فقط یک منبع کندل استفاده شود. timestamp بسته‌شدن کندل در کل سری یکتا است؛ دو منبع با timestamp یکسان یا دو کندل هم‌زمان دیگر به‌عنوان دو مشاهده شمرده نمی‌شوند.
- درس ۴۷: هر رکورد باید `funding_interval_minutes` منطبق با policy داشته باشد؛ اختلاف بازهٔ funding موجب رد داده می‌شود. `max_time_skew_ms` اجباری است و اختلاف زمانی venueها بیش از حد مجاز موجب وضعیت partial/abstain می‌شود.
- درس ۴۹: `max_time_skew_ms` اجباری شد؛ snapshotهای عمق فقط وقتی قابل مقایسه‌اند که فاصلهٔ زمانی بین venueها در محدودهٔ policy باشد.
- سه تست regression برای این موارد اضافه شد. این اصلاحات فقط قراردادهای دادهٔ درس‌های ۴۶، ۴۷ و ۴۹ را سخت‌گیرانه‌تر می‌کنند؛ به هیچ‌وجه دادهٔ زنده یا اتصال provider را اثبات نمی‌کنند.


## درس‌های ۵۱ تا ۵۵ — توسعهٔ موتور شواهد و ممیزی نهایی ۱ تا ۵۴

| درس | موضوع | تابع | قرارداد و مرزبندی |
|---:|---|---|---|
| ۵۱ | ساختار سررسید قراردادهای آتی | `analyze_futures_curve` | مقایسهٔ قیمت قراردادهای سررسیددار با spot مرجع زمان‌دار؛ محاسبهٔ basis سالانه‌شده و شیب منحنی. پیش‌بینی قیمت یا رأی جهت‌دار تولید نمی‌کند. |
| ۵۲ | تمرکز حجم معاملات Spot بین venueها | `analyze_spot_volume_concentration` | محاسبهٔ HHI و تعداد مؤثر venueها از حجم گزارش‌شده در پنجرهٔ زمانی یکسان. تمرکز حجم به‌تنهایی اثبات wash trading نیست. |
| ۵۳ | همبستگی بازده چند دارایی | `analyze_cross_asset_correlation` | محاسبهٔ Pearson روی بازده‌های هم‌زمان و سری‌های بدون شکاف؛ مجزا از قدرت نسبی نامزد در درس ۲۸. |
| ۵۴ | نزدیکی رویدادهای زمان‌بندی‌شده | `analyze_scheduled_event_window` | شمارش رویدادهای تقویمی در پنجرهٔ قبل/بعد؛ نیازمند اعلام پوشش چندمنبعی و مستقل از تحلیل احساسات خبر است. کامل‌بودن تقویم به‌طور مستقل اثبات نمی‌شود. |
| ۵۵ | ممیزی نهایی درس‌های ۱ تا ۵۴ | `coordinate_lessons_1_to_54` | کنترل تکمیل، وضعیت، زمان، Source/Evidence ID، هم‌پوشانی و آمادگی درس ۵۰؛ هماهنگ‌کنندهٔ غیررأی‌دهنده. |

### قرارداد ورودی و اتصال
- ورودی خط لولهٔ جدید: `lessons_51_to_55_payload`.
- درس ۵۱: `futures_curve` و `futures_curve_policy`. هر قرارداد باید instrument، venue، شناسهٔ قرارداد، سررسید آینده، قیمت، زمان snapshot، زمان دسترس‌پذیری و Evidence ID داشته باشد. Spot مرجع نیز باید قیمت، منبع، زمان مشاهده، زمان دسترس‌پذیری و Evidence ID معتبر داشته باشد. اختلاف زمانی spot و قراردادها محدود است.
- درس ۵۲: `spot_volume_by_venue` و `spot_volume_policy`. همهٔ venueها باید دقیقاً یک پنجرهٔ شروع/پایان یکسان، حجم پایهٔ غیرمنفی و شناسه‌های یکتا داشته باشند؛ حجم کل صفر یا پوشش ناکافی باعث partial می‌شود.
- درس ۵۳: `cross_asset_returns` و `cross_asset_policy`. حداقل تعداد دارایی و نمونه باید تأمین شود؛ زمان‌های مشترک باید منظم و هم‌فاصله باشند. سری ناقص، ناهم‌زمان یا با واریانس صفر قابل قبول نیست.
- درس ۵۴: `scheduled_events` و `event_calendar_policy`. Policy باید صریحاً `coverage_complete=True`، بازهٔ پوشش شامل تمام پنجرهٔ مورد بررسی و حداقل تعداد منبع تقویم را اعلام کند. این اعلام، تضمین مستقل کامل‌بودن تقویم نیست.
- درس ۵۵ تمام درس‌های ۱ تا ۵۴ را بررسی می‌کند و فقط در صورت `lesson50.audit_ready=True` و نبود نقص/تعارض/هم‌پوشانی آماده می‌شود.
- خروجی درس‌های ۵۱ تا ۵۴ زمینه‌ای و غیرجهت‌دار است؛ درس ۵۵ هیچ رأی معاملاتی یا امتیاز Genesis تولید نمی‌کند.

### اتصال موتور و محدودیت اثبات
- `run_full_genesis_evidence` اکنون `lessons_51_to_55_payload` را به runner جدید وصل می‌کند و خروجی‌های ۵۱ تا ۵۴ و ممیزی ۵۵ را جداگانه برمی‌گرداند.
- CI فایل `tests/test_storm_genesis_lessons_51_55.py` را اجرا می‌کند.
- تمام مسیر همچنان `SHADOW_ONLY` و read-only است؛ `genesis_score=null`، `verdict=UNKNOWN`، سفارش واقعی خاموش و Radar بدون تغییر باقی می‌ماند.
- تست‌های مصنوعی فقط منطق محاسبات و قراردادهای داده را می‌سنجند؛ وجود feed واقعی، صحت ادعای پوشش تقویم، اتصال V23.0.334 و آزمون end-to-end را اثبات نمی‌کنند.


## درس‌های ۵۶ تا ۶۰ — کیفیت شواهد خبری و ممیزی مرحله‌ای

| درس | موضوع | تابع | قرارداد و محدودیت |
|---:|---|---|---|
| ۵۶ | هویت و منشأ خبر | `audit_news_articles` | اعتبارسنجی URL امن از دامنه‌های صریح RSS، زمان انتشار، زمان دریافت، منبع و شناسهٔ هش پایدار؛ اصالت رمزنگاری‌شده یا درستی ادعا را اثبات نمی‌کند. |
| ۵۷ | ارتباط خبر با دارایی | `map_news_assets` | فقط با alias registry صریح و قابل بازبینی؛ ذکرنشدن دارایی مساوی ارتباط قطعی نیست. |
| ۵۸ | خوشه‌بندی بازنشر و خبرهای هم‌داستان | `cluster_syndicated_articles` | شباهت عنوان/URL و نزدیکی زمانی را برای جلوگیری از شمردن یک خبر به‌عنوان چند رویداد به‌کار می‌برد؛ تعداد رسانه‌ها معادل رویدادهای مستقل نیست. |
| ۵۹ | واکنش توصیفی قیمت پس از خبر | `measure_closed_bar_news_reaction` | فقط کندل بسته‌شده، منبع ثابت، زمان‌بندی منظم و پنجرهٔ صریح؛ رابطهٔ علّی یا احتمال سود را اثبات نمی‌کند. |
| ۶۰ | ممیزی نهایی درس‌های ۱ تا ۵۹ | `coordinate_lessons_1_to_59` | هماهنگ‌کنندهٔ غیررأی‌دهنده؛ نیازمند آمادگی ممیزی ۵۵، داده و زمان معتبر و نبود هم‌پوشانی حل‌نشده. |

### قرارداد ورودی
- Runner: `run_lessons_56_to_60` با payload به نام `lessons_56_to_60_payload`.
- ورودی‌های اصلی: `articles`، `feed_metadata`، `article_policy`، `target_asset`، `asset_alias_registry`، `syndication_policy`، `closed_bars` و `reaction_policy`.
- Lesson 56 فقط RSS از CoinDesk و CoinTelegraph را با URLهای HTTPS روی میزبان‌های مجاز می‌پذیرد. زمان بدون timezone، خبر آینده، کش stale و نبود observed/available time پذیرفته نمی‌شود.
- Lesson 57 بدون alias registry صریح، نام دارایی را حدس نمی‌زند.
- Lesson 58 از چند منبع یک syndicated story را به چند event مستقل تبدیل نمی‌کند.
- Lesson 59 فقط با timestamp کندل‌های بسته، source ID یکتا و فاصلهٔ زمانی پیوسته سنجش انجام می‌دهد؛ برآورد صرفاً توصیفی است.
- Lesson 60 فقط با تکمیل درس‌های ۱ تا ۵۹ و `lesson55.audit_ready=True` آماده می‌شود.

## درس‌های ۶۱ تا ۶۴ — سلامت فید و اتصال مستقیم به پنل اخبار V23.0.334

| درس | موضوع | تابع | قرارداد و محدودیت |
|---:|---|---|---|
| ۶۱ | سلامت و تازگی منبع خبر | `audit_news_feed_health` | per-provider cache state، آخرین زمان مشاهده، دسترس‌پذیری، عمر کش و خطای دریافت را بررسی می‌کند؛ stale fallback را تازه محسوب نمی‌کند. |
| ۶۲ | اصلاحیه، به‌روزرسانی و پس‌گرفتن خبر | `audit_article_lifecycle` | lineage اصلاح/ابطال را فقط با شناسه‌های صریح بررسی می‌کند؛ نبود این metadata از RSS فعلی به معنی «هیچ اصلاحیه‌ای وجود ندارد» نیست و وضعیت را partial نگه می‌دارد. |
| ۶۳ | snapshot اطلاعاتی بدون نگاه به آینده | `build_point_in_time_news_snapshot` | بستهٔ خبر را با SHA-256 و cutoff تصمیم منجمد می‌کند؛ انتشار/دسترسی بعد از cutoff یا snapshot کهنه رد می‌شود. |
| ۶۴ | پل اخبار V23 به Storm Genesis | `bridge_news_to_genesis` | payload واقعی `build_news_alert` و `/api/news/impact` را به `news-evidence-v1` تبدیل می‌کند؛ خروجی فقط زمینهٔ خبر است، نه رأی، score یا مجوز معامله. |

### اتصال به برنامه
- ماژول خبر V23.0.334 از دو RSS یعنی CoinDesk و CoinTelegraph، شاخص Fear & Greed از Alternative.me و تقویم رویدادهای USD از Forex Factory استفاده می‌کند.
- `backend/news.py` اکنون برای هر provider وضعیت جداگانهٔ `fresh`، `cache_hit`، `stale_fallback` یا `unavailable` و زمان مشاهده/دسترسی را در `genesis_news_feed` برمی‌گرداند.
- هر خبر RSS دارای URL canonical، source/source_group، published/observed/available timestamps و شناسهٔ پایدار SHA-256 است. شناسهٔ مشتق‌شده برای trace/dedup است و امضای رمزنگاری‌شدهٔ ناشر نیست.
- endpoint موجود `/api/news/impact` همان فیلدهای قبلی را حفظ می‌کند و فقط `genesis_news_feed` و `genesis_news_context` را اضافه می‌کند. پنل قبلی خبر، شاخص ترس/طمع، رویدادهای تقویمی و `block_trading` حذف یا بازتعریف نشده‌اند.
- UI موجود `#newsPanel/#newsBody` وضعیت جداگانهٔ «Genesis · اخبار» را نمایش می‌دهد. وضعیت `NEWS_PANEL_ONLY` فقط آمادگی بستهٔ خبری را گزارش می‌کند؛ هرگز ادعای آماده‌بودن زنجیرهٔ کامل درس‌های ۱ تا ۶۴ را نمی‌کند.
- RSS headlineها به‌صورت خودکار bullish/bearish طبقه‌بندی نمی‌شوند. فیلد sentiment موجود همچنان `neutral/not_available` است؛ Fear & Greed نیز به‌عنوان منبع مستقل نمایش داده می‌شود و جانشین احساسات خبر نیست.
- هشدار موجود رویداد اقتصادی نزدیک و فیلتر `block_trading` دست‌نخورده است. Lesson 64 فقط آن را به‌عنوان وضعیت عملیاتی موجود ثبت می‌کند و آن را به رأی Genesis تبدیل نمی‌کند.
- در اتصال کامل موتور، ورودی خبری از طریق `lessons_61_to_64_payload.news_alert` تحویل runner می‌شود. `lesson_results_1_to_60` نیز باید نتیجه‌های واقعی upstream را شامل شود تا `bridge_ready` اصلاً امکان true شدن داشته باشد.
- چون RSS فعلی metadata اصلاحیه/ابطال کامل ارائه نمی‌کند، Lesson 62 به‌درستی partial می‌ماند. نباید نبود فیلد را به نبود اصلاحیه تعبیر کرد.

### محدودیت اثبات و ایمنی
- تست‌های ماژول جدید، سناریوهای مصنوعی برای تاریخ/منبع/کش/عدم نگاه به آینده را پوشش می‌دهند. تست‌های برنامه نیز قرارداد `build_news_alert` و UI/API را در کد استخراج‌شده بررسی می‌کنند؛ این تست‌ها موفقیت دریافت اینترنت در همهٔ اجراها یا اصالت ادعای ناشران را ثابت نمی‌کنند.
- برای اتصال کامل باید runner اصلی با payload زمان‌دار و واقعی V23 اجرا شود؛ اجرای فعلی در CI جای آزمون زندهٔ شبکه و end-to-end روی نصب کاربر نیست.
- هر ۹ درس ۵۶ تا ۶۴ non-voting و read-only هستند. `genesis_score=null`، `verdict=UNKNOWN`، سفارش واقعی خاموش و Radar بدون تغییر باقی می‌مانند.


## ممیزی و اصلاح اتصال واقعی اخبار و رأی‌گیری چندمرحله‌ای — ۲۹ نوامبر ۲۰۲۶

### اشکال‌های پیدا‌شده و اصلاح‌شده
- در RSS قبلاً عنوان یکسان در دو ناشر با کلید عنوان کوتاه deduplicate می‌شد؛ این کار شاهد مستقل ناشر دوم را قبل از Lesson 58 حذف می‌کرد. اکنون dedup اولیه درون هر ناشر و بر اساس URL canonical انجام می‌شود تا نسخهٔ CoinDesk و CoinTelegraph از یک داستان هر دو به Lesson 58 برسند.
- بستهٔ خبری Genesis قبلاً فقط همان پنج عنوانی را می‌گرفت که برای نمایش UI کوتاه شده بود. اکنون نمایش رابط همچنان پنج خبر است، اما بستهٔ شواهد تمام رکوردهای دریافتی از هر دو RSS را نگه می‌دارد.
- زمان fetch تقویم اقتصادی قبلاً به‌عنوان `published_at_ms` درج می‌شد؛ این زمان انتشار واقعی ناشر نیست. اکنون `published_at_ms=null` و `first_seen_at_ms` جدا ثبت می‌شود؛ Lesson 64 نیز فقط first-seen را برای تقویم زمان‌بندی‌شده می‌پذیرد و زمان انتشار را جعل نمی‌کند.
- timestamp عددی `published_at_ms` که در قرارداد واقعی `genesis_news_feed` استفاده می‌شود، اکنون مستقیماً در Lesson 56 پذیرفته می‌شود. source_id رکورد نیز با provider ادعاشده تطبیق داده می‌شود و زمان observed/available هر خبر کنترل می‌شود.
- timestamp تقویم اقتصادی بدون timezone دیگر با فرض UTC تبدیل نمی‌شود؛ ردیف مبهم حذف می‌شود.
- `run_full_genesis_evidence` اکنون `articles`، `feeds`، `symbol` و alias registry واقعی داخل `news_alert.genesis_news_feed` را به Lesson 56–60 منتقل می‌کند. سیاست پیش‌فرض مقاله: عمر حداکثر ۱۵ دقیقه و حداکثر ۲ ثانیه اختلاف ساعت منبع؛ سیاست خوشه‌بندی: شباهت عنوان ۰٫۹۴ و فاصلهٔ انتشار ۲ ساعت. این مقادیر فقط آستانهٔ provenance/dedup هستند، نه confidence یا احتمال سود.
- alias registry فقط برای نمادهای شناخته‌شدهٔ فهرست برنامه عرضه می‌شود؛ نماد ناشناخته بدون نام مستعار حدسی می‌ماند و Lesson 57 باید abstain/partial کند.
- Lesson 63 هویت منابع را از metadata خود feed نیز برمی‌دارد؛ بنابراین نبود headline به‌تنهایی باعث گم‌شدن source identity تقویم/فید نمی‌شود.
- Lesson 60 اکنون علاوه بر ممیزی، ballotهای دامنه‌ای درس 40 را با سه حوزهٔ جهت‌دار جدید درس‌های 41، 43 و 44 تجمیع می‌کند. خودش همچنان `independent_vote=false` است و رأی مستقل اضافه نمی‌کند. درس 42، درس 48 مشتق‌شده، درس‌های 46–59 زمینه‌ای و درس‌های 61–64 خبری/کیفیت داده، رأی جهت‌دار نمی‌سازند.

### آیا همهٔ درس‌ها رأی مستقل دارند؟
خیر. همهٔ درس‌ها در زنجیرهٔ شواهد/ممیزی بررسی می‌شوند، اما هر درس یک رأی مستقل نمی‌سازد. هماهنگ‌کننده فقط وقتی یک مشاهده را وارد ballot دامنه‌ای می‌کند که وضعیت آن معتبر و زمان‌دار باشد و خروجی‌اش یک `stance` استاندارد از نوع `supports`، `contradicts` یا `neutral` داشته باشد. نبود stance، دادهٔ ناقص یا وضعیت نامعتبر رأی جهت‌دار تولید نمی‌کند.

**تفکیک نقش‌ها در کد فعلی:**
- درس‌های ۱ تا ۵ هندسهٔ بازار/کندل، بازده و ریسک، کیفیت حجم و ساختار swing را می‌سنجند. این‌ها شواهد پایه‌اند؛ خروجی‌هایشان به‌خودی‌خود رأی مستقل استاندارد ندارند. درس ۵ ساختار روند را می‌دهد و به Lesson 12/21 خوراک می‌دهد.
- درس‌های ۶ تا ۱۱ نوسان، نواحی حمایت/مقاومت، order flow، مشتقات، breadth و correlation را به‌صورت ویژگی/زمینه ثبت می‌کنند؛ در خروجی فعلی همهٔ آن‌ها stance جهت‌دار استاندارد ندارند.
- درس ۱۲ صرفاً تجمیع ساختار/نوسان/breadth است و رأی دوم نمی‌سازد. درس ۱۳ و ۱۴ سنجش فشار نقدشوندگی/ریسک آبشاری هستند. درس ۱۵ دروازهٔ کیفیت و زمان داده است، نه رأی بازار.
- درس ۱۶ رویداد و ریسک خبری ساختاریافته را نگه می‌دارد؛ direction طبقه‌بندی‌شده از caller می‌آید و NLP یا حقیقت‌سنجی خودکار انجام نمی‌شود. درس ۱۷ می‌تواند stance احساسات جمعی بسازد، اما این احساسات به‌خودی‌خود رأی long/short مختص نامزد نیست. درس ۱۸ زمان‌بندی عرضه را ثبت می‌کند. درس ۱۹ stance آن صریحاً `execution_feasibility_only` است: تأیید امکان اجرا، نه جهت قیمت.
- درس ۲۱ هم‌راستایی تایم‌فریم‌ها را به‌صورت bullish/bearish/neutral گزارش می‌کند. درس ۲۲ «سلامت/یکپارچگی قیمت بین venueها» و درس ۲۳ «گسترش/انقباض فعالیت شبکه» هستند؛ stance آن‌ها کیفیت/زمینهٔ بازار را بیان می‌کند، نه لزوماً جهت معاملهٔ نامزد. درس ۲۴ اعتبارسنجی Walk-forward و gate است، نه رأی جهت بازار.
- درس ۲۶ یادگیری کندل روز قبل و مشاهدات روزانه را به‌صورت gate/زمینه جدا نگه می‌دارد. درس ۲۷ خوشه‌بندی نوسان و درس ۲۹ ریسک تمرکز exposure هستند. درس ۲۸ قدرت نسبی نامزد در cohort را به‌صورت supports/contradicts می‌سنجد.
- درس ۳۱ صریحاً `candidate_side` می‌گیرد و انحراف از VWAP را side-aware می‌سنجد. درس‌های ۳۲ تا ۳۴ به‌ترتیب ریسک دنبالهٔ زیان، سلامت peg استیبل‌کوین و سلامت عملیاتی venue را می‌سنجند؛ تناقض آن‌ها ریسک/مانع نامزد است، نه سیگنال فروش.
- درس ۳۶ فشار funding را با `candidate_side` می‌سنجد؛ ۳۷ فشار سطح اختیار، ۳۸ بازیابی عمق و ۳۹ گسست basis را گزارش می‌کنند. خروجی‌های contradicted در این خانواده‌ها ریسک carry/market quality هستند و نباید «بازار نزولی» تفسیر شوند.
- درس ۴۱ فشار liquidation سمت نامزد را می‌سنجد و در حالت adverse آن را contradict می‌کند؛ درس ۴۲ تغییر OI را neutral نگه می‌دارد؛ درس ۴۳ imbalance دفتر سفارش و ۴۴ جریان aggressor را با سمت نامزد هم‌تراز می‌کنند. درس ۴۸ فقط مشتق ۴۱+۴۲ است و رأی دوم نمی‌دهد.
- درس‌های ۴۶، ۴۷ و ۴۹ زمینهٔ نوسان/funding dispersion/depth fragmentation هستند. درس‌های ۵۱ تا ۵۴ زمینهٔ منحنی آتی/تمرکز حجم/همبستگی/تقویم‌اند. درس‌های ۵۶ تا ۵۹ منشأ خبر، mapping دارایی، dedup و واکنش توصیفی کندل‌اند. درس‌های ۶۱ تا ۶۴ سلامت فید، چرخهٔ اصلاحیه، snapshot و پل خبر هستند. این گروه‌های جدید به‌صورت خودکار جهت بازار رأی نمی‌دهند.
- درس‌های ۲۰، ۲۵، ۳۰، ۳۵، ۴۰، ۴۵، ۵۰، ۵۵ و ۶۰ checkpoint/coordinator/audit هستند و رأی مستقل ندارند.

**معنای رأی Lesson 60:**
- Lesson 40 دامنه‌های مرحلهٔ قبل را تحویل می‌دهد؛ Lesson 60 آن‌ها را با ورودی‌های ۴۱، ۴۳ و ۴۴ کامل می‌کند. Lesson 60 خودش `independent_vote=false` دارد.
- فیلد `ballot_lesson_ids` دقیقاً lesson IDهایی را نشان می‌دهد که در همان اجرا stance غیرخنثیِ supports/contradicts داشته‌اند. بنابراین فهرست رأی‌دهندگان ثابت نیست؛ به داده، کیفیت، زمان و سمت نامزد وابسته است.
- `SUPPORTS_EVIDENCE` و `CONTRADICTS_EVIDENCE` یعنی شواهد از بستهٔ نامزد پشتیبانی یا با آن مخالفت دارند. این‌ها نه برچسب صعودی/نزولی‌اند و نه مجوز خرید/فروش. خطر اجرا، سلامت منبع و فشار نقدشوندگی ممکن است «مخالفت با نامزد» باشند بدون اینکه معنای بازار نزولی بدهند.
- حداقل سه دامنهٔ غیرخنثی و نبود تعارض لازم است. نقص، هم‌پوشانی یا تضاد دامنه‌ای باعث `ABSTAIN` می‌شود.


### نمره و نتیجه
- هیچ خروجی ۱ تا ۱۰ معتبر یا کالیبره‌شده‌ای هنوز در موتور فعال نشده است. `genesis_score=null` و `verdict=UNKNOWN` باید حفظ شود.
- `consensus_vote` فقط هم‌راستایی شواهد در چند دامنه را بیان می‌کند و معادل احتمال سود یا تأیید معامله نیست.
- Lesson 60 می‌تواند `SUPPORTS_EVIDENCE` یا `CONTRADICTS_EVIDENCE` را فقط با audit آماده، حداقل سه دامنهٔ جهت‌دار و نبود تعارض بین‌دامنه‌ای گزارش کند؛ هر نقص یا تعارض باعث `ABSTAIN` می‌شود.
- برای Lesson 59، caller باید کندل‌های بسته‌شده، source/evidence IDs، فاصلهٔ زمانی و policy صریح واکنش را ارائه کند. نبود آن عمداً audit مرحله‌ای ۶۰ را می‌بندد.
- RSS فعلی metadata کامل اصلاحیه/پس‌گرفتن خبر ارائه نمی‌کند؛ بنابراین Lesson 62 می‌تواند partial باقی بماند. بستهٔ خبری پنل ممکن است آماده باشد، اما این به معنی آماده بودن زنجیرهٔ کامل Genesis نیست.

### تست تکمیلی
تست‌های regression اکنون شامل حفظ دو ناشر هم‌عنوان، ارسال همهٔ خبرهای RSS به Genesis، پذیرش timestamp میلی‌ثانیه‌ای واقعی، عدم جعل زمان انتشار تقویم، اتصال payload خبری به Lesson 56 تا 58، و اضافه‌شدن domain ballot درس‌های 41/43/44 به Lesson 60 هستند. تست‌های مصنوعی فقط منطق و قراردادها را اعتبارسنجی می‌کنند؛ دریافت زندهٔ providerها، حقیقت محتوای خبر، و آمادگی معاملاتی را اثبات نمی‌کنند.

## مرز اتصال اجرایی V23.0.334 و Genesis کامل — وضعیت ممیزی

برای جلوگیری از برداشت اشتباه، اتصال فعلی دو لایهٔ جدا دارد:

1. **پنل اخبار V23.0.334:** مسیر /api/news/impact در backend/api.py تابع build_news_alert(symbol) را صدا می‌زند. این تابع بستهٔ genesis_news_feed و خلاصهٔ NEWS_PANEL_ONLY را تولید می‌کند؛ رابط فقط آمادگی ورودی خبر را نشان می‌دهد. این مسیر در حال حاضر run_full_genesis_evidence را اجرا نمی‌کند.
2. **موتور کامل ۱ تا ۶۴ در مخزن آموزشی:** backend/learning/storm_genesis_consensus.py خبر را از فیلد top-level news_alert می‌پذیرد و آن را به Lesson 56–60 و 61–64 وصل می‌کند. این runner در مخزن saeidroo/Sang و CI موجود است، اما خود فایل runner و مجموعهٔ کامل ماژول‌های درس‌های ۱ تا ۵۵ داخل ZIP برنامهٔ V23.0.334 کپی نشده‌اند.

بنابراین:
- آزمون پنل خبر ثابت می‌کند V23 می‌تواند بستهٔ زمان‌دار و شناسه‌دار بسازد و news_packet_ready را گزارش کند.
- این آزمون **ثابت نمی‌کند** که با کلیک یا اجرای خود برنامه، همهٔ ۶۴ درس در همان نسخه اجرا و رأی نهایی صادر می‌شود.
- در اجرای panel-only مقدارهای full_curriculum_ready=False و bridge_ready=False به‌درستی باقی می‌مانند.
- برای اتصال کامل درون برنامه، باید ماژول‌های ۱ تا ۶۴ و runner به ZIP برنامه منتقل شوند، یک endpoint صریح برای اجرای runner ساخته شود، payloadهای واقعی سایر حوزه‌ها به آن برسند، و تست Flask/API و end-to-end روی دادهٔ زنده اجرا شود. این مرحله هنوز انجام نشده است.

این محدودیت به‌صورت عمدی در گزارش ساخت V23.0.334 نیز ثبت شده است؛ بستهٔ فعلی adapter اخبار و پنل را تحویل می‌دهد، نه ادعای موتور معاملاتی ۶۴درسیِ نصب‌شده و آمادهٔ تولید.


## ثبت نهایی تکمیل درس ۵ — ۳۰ نوامبر ۲۰۲۶

درس ۵ با وضعیت `approved` و نمرهٔ **۹ از ۱۰** ثبت شد. نمرهٔ تجمعی درس‌های تأییدشدهٔ ۳، ۴ و ۵ برابر **۹٫۳۳ از ۱۰** است: `round((10 + 9 + 9) / 3, 2)`. تعداد درس‌های تأییدشده ۳ و درس‌های بدون نمره ۶۱ است؛ هیچ درس ناقصی به‌عنوان صفر محاسبه نمی‌شود.

شواهد درس ۵: تست Foundation با آرشیوهای تاریخی **197 passed**؛ تست یکپارچه Genesis با **438 passed, 10 skipped**؛ ZIP Audit موفق. گزارش کامل، rubric و محدودیت‌ها در `LESSON_05_CONFIRMED_SWINGS_AND_TREND_STRUCTURE_FA.md` ثبت شده‌اند.

این نمره‌ها کیفیت اجرای درس‌ها را می‌سنجند، نه دقت پیش‌بینی یا سودآوری. Genesis همچنان `SHADOW_ONLY` و فاقد مجوز معامله است. هیچ جریان دادهٔ زنده، polling یا سفارش واقعی فعال نشده است.


## ثبت نهایی تکمیل درس ۶ — ۳۰ نوامبر ۲۰۲۶

درس ۶ با نمرهٔ **۱۰ از ۱۰** و وضعیت `approved` در `backend/learning/storm_genesis_lesson_grade_registry.json` ثبت شد. اصلاح کلیدی این مرحله، حذف ATR% جاری از توزیع مرجع q25/q75 بود تا مشاهدهٔ جاری آستانهٔ طبقه‌بندی خودش را تغییر ندهد. همچنین interval کندل برای Lesson 6 اجباری شد و دادهٔ ناقص، duplicate، gap و ترتیب نامعتبر fail-closed می‌شوند.

### شواهد تأیید نهایی
- Foundation با آرشیوهای رسمی checksum-verified: **265 passed**، run **46389582131**.
- مجموعهٔ Genesis: **447 passed, 17 skipped**، run **46390069334**.
- ZIP Audit: موفق، run **46390069395**.

پوشش تاریخی: BTCUSDT و ETHUSDT در تایم‌فریم روزانهٔ سال ۲۰۲۳، ساعتی ماه‌های مه و ژوئن ۲۰۲۲، و ۱۵ دقیقه‌ای ماه‌های مه و ژوئن ۲۰۲۲. این اعتبارسنجی اختصاصی ICP نیست.

### میانگین درس‌های تأییدشده
| درس | نمره |
|---|---:|
| ۳ | ۱۰ |
| ۴ | ۹ |
| ۵ | ۹ |
| ۶ | ۱۰ |
| **میانگین** | **۹٫۵ از ۱۰** |

۴ درس تأییدشده و ۶۰ درس بدون نمره‌اند. درس‌های بدون نمره از میانگین حذف می‌شوند و هرگز صفر فرض نمی‌شوند. این نمره‌ها کیفیت فنی درس‌ها را می‌سنجند، نه دقت پیش‌بینی یا سودآوری.

Genesis همچنان `SHADOW_ONLY` است؛ امتیاز نهایی بازار، verdict معاملاتی و سفارش واقعی فعال نشده‌اند. دادهٔ زنده نیز تا پایان ممیزی همهٔ ۶۴ درس ممنوع است.


## شروع ممیزی درس ۷ — ۳۰ نوامبر ۲۰۲۶

- مبنای شروع: commit `dff6b63e3506596f9e18b870367234a65397a407`؛ وضعیت اولیهٔ درس ۷ فقط مستندات و تست‌های محدود موجود بود و نتیجهٔ نهایی CI برای آن ثبت نشده بود.
- ضعف قراردادی کشف‌شده: `expected_interval_ms` اختیاری بود؛ در نتیجه gapهای زمانی در صورت ارسال نکردن interval می‌توانستند بی‌صدا وارد استخراج pivot شوند.
- اصلاح کد: interval اجباری شد؛ نبود interval به `invalid_request` و فاصلهٔ نامنظم به `invalid_data` منتهی می‌شود.
- تست‌های جدید: نبود interval، gap، failed upside break و failed downside break؛ فایل تاریخی مستقل برای آرشیوهای checksum-verified نیز افزوده شد.
- CI نهایی روی commit `c8b4b829b3caa08d9d4daaf43906fb9035015143`: Genesis run `46392230612` با 451 passed و 24 skipped؛ Foundation run `46392230588` با 276 passed و آرشیوهای checksum-verified؛ ZIP Audit run `46392230678` موفق.
- علت skip در Genesis: تست‌های وابسته به آرشیو در workflow واحد بدون متغیرهای آرشیو skip می‌شوند؛ تست تاریخی درس ۷ در Foundation workflow اجرا و pass شده است.
- وضعیت درس ۷: `in_progress`؛ هیچ نمره‌ای ثبت نشده تا ممیزی مفهومی نهایی، مرزبندی شواهد و مرور تداخل با درس‌های دیگر تکمیل شود.


## تکمیل و نمره‌دهی درس ۷ — ۳۰ نوامبر ۲۰۲۶

- ممیزی الگوریتم خوشه‌بندی نشان داد شرط فاصله از میانگین جاری می‌توانست pivotهای نزدیکِ زنجیره‌ای را به ناحیه‌ای با عرض بیش از tolerance تبدیل کند.
- اصلاح: خوشه‌بندی قطعی با محدودیت عرض کل ناحیه نسبت به midpoint؛ فیلد `cluster_width_pct` به هر zone افزوده شد.
- تست‌های جدید: جلوگیری از chain drift، ثبات نتیجه در جابه‌جایی ترتیب ورودی، و محدودیت عرض zone در آرشیوهای تاریخی.
- Foundation روی commit کد/تست `45344d2879c0830496e548439a6d117302807530`: run `46393641678` موفق، **278 passed**.
- Genesis روی همان commit: run `46393641779` موفق، **453 passed, 24 skipped**.
- ZIP Audit روی همان commit: run `46393641742` موفق.
- نمرهٔ نهایی درس ۷: **۹ از ۱۰**؛ یک امتیاز کسر شده چون چرخهٔ عمر/فرسودگی ناحیه، برخوردهای مستقل واقعی و شکست چندکندلیِ تأییدشده با حجم هنوز پیاده و آزموده نشده‌اند.
- میانگین درس‌های تأییدشدهٔ ۳ تا ۷: **۹٫۴ از ۱۰**؛ پنج درس واجد شرایط هستند و ۵۹ درس دیگر بدون نمره از میانگین خارج‌اند.
- این نمره کیفیت پیاده‌سازی و ممیزی را می‌سنجد؛ نه دقت پیش‌بینی، سودآوری یا مجوز معامله. Genesis همچنان SHADOW_ONLY و بدون سفارش واقعی است.


## ممیزی آغاز درس ۸ — ۳۰ نوامبر ۲۰۲۶

- شروع ممیزی analyze_order_flow و _parse_orderbook؛ بدون فعال‌سازی دادهٔ زنده و بدون سفارش واقعی.
- اصلاح imbalance دفتر سفارش برای مقایسهٔ تعداد level برابر دو سمت، جلوگیری از اثر مصنوعی snapshot نامتقارن.
- اصلاح ترتیب اعتبارسنجی sequence نسبت به ثبت trade ID؛ sequence منفی/نامعتبر دیگر نمی‌تواند شناسه را مسموم کند.
- ردیف‌های malformed اکنون در rejected.invalid ثبت می‌شوند؛ book ارسالی نامعتبر در حضور trades معتبر وضعیت کلی را partial می‌کند.
- Genesis CI: run 46413555315 موفق، 459 passed, 24 skipped.
- Foundation CI run 46413554996 نیز موفق شد: 283 passed و آرشیوهای OHLCV با checksum تأیید شدند؛ این شواهد به معنی اعتبارسنجی تاریخی L2 نیست. درس ۸ بدون نمره و در وضعیت in_progress باقی می‌ماند.
- محدودیت‌های باقی‌مانده: تطبیق دقیق venue/quote currency/quantity unit/contract multiplier، scope مربوط به sequence stream، و شواهد تاریخی مستقل برای L2/OFI. این درس هنوز وارد aggregate نشده است.


### ثبت نتیجهٔ ممیزی دوم درس ۸ — ۳۰ نوامبر ۲۰۲۶

- اصلاح تکمیلی: sequenceهای trade IDهای متعارضِ حذف‌شده دیگر وارد محاسبهٔ sequence_gap_count نمی‌شوند؛ تستی هم افزوده شد که فاصلهٔ ۱۰ تا ۱۵ را چهار مقدار میانی می‌شمارد.
- Genesis run 46414294140: موفق، 462 passed و 24 skipped.
- ZIP Audit run 46414294135: موفق.
- Foundation run 46414294114: موفق، 286 passed با آرشیوهای OHLCV checksum-verified؛ روی همان commit نهایی تست‌ها.
- وضعیت درس ۸ همچنان in_progress و فاقد نمره است؛ هیچ رکوردی به grade registry یا میانگین 9.4 اضافه نشده است.


### پیشرفت جدید درس ۸ — قرارداد واحدهای بازار

- `analyze_order_flow` اکنون به `expected_market_context` کامل نیاز دارد: venue، instrument_id، quote_currency، quantity_unit و contract_multiplier مثبت و finite.
- هر trade و orderbook باید با همان context منطبق باشد؛ mismatch رد می‌شود.
- quote notional اکنون با فرمول price × quantity × contract_multiplier و در quote_currency محاسبه می‌شود؛ بدون context خروجی fail-closed و بدون notional است.
- `run_context`، context را از `order_flow_market_context` دریافت می‌کند و همچنان shadow-only/read-only باقی می‌ماند.
- تست‌های جدید برای context ناقص، multiplier، mismatch چهار مشخصه و اتصال run_context افزوده شده‌اند.
- درس ۸ همچنان بدون نمره است تا CI نهایی و اعتبارسنجی point-in-time/تاریخی تکمیل شود.


### پیشرفت درس ۸: کنترل ترتیب زمانی و scope جریان

- snapshot دفتر سفارش که پس از آخرین trade پذیرفته‌شده ثبت شده باشد، اکنون برای آن batch رد می‌شود؛ imbalance/depth/spread آن null می‌شود تا داده آینده وارد تفسیر معامله نشود.
- خروجی latest_trade_timestamp_ms، book_trade_alignment و book_age_at_latest_trade_ms اضافه شد.
- sequence_gap_count فقط با sequence_scope_id یکسان و معتبر محاسبه می‌شود؛ بدون scope، notional معامله محفوظ است اما sequence diagnostic کنار گذاشته می‌شود.
- ترتیب timestamp باید با sequence افزایشی سازگار باشد؛ در صورت وارونگی، gap null و sequence_time_order_valid=false می‌شود.
- تست‌های chronology، stale snapshot، scope ناقص و sequence/time inversion افزوده شده‌اند.
- این هنوز replay کامل L2 event و OFI/cancellation flow نیست؛ درس ۸ بدون نمره باقی است تا CI نهایی و داده تاریخی واقعی بررسی شود.

- کنترل تکمیلی قرارداد: `price_basis` هم اجباری شد؛ فعلاً فقط `quote_per_quantity_unit` پشتیبانی می‌شود و قراردادهای inverse یا مبهم برای جلوگیری از فرمول notional اشتباه رد می‌شوند.


### پیشرفت درس ۸: موتور replay آفلاین دفتر سفارش

- `replay_orderbook_diffs` اضافه شد: snapshot anchor + depth diffs، کنترل continuity شناسه‌های update، event-time regression، حذف eventهای آینده، حذف level با quantity صفر و pruning به max_depth پس از هر update.
- OFI سطح بهترین bid/ask به‌صورت event-group محاسبه می‌شود؛ کاهش quantity به‌اشتباه cancellation قطعی نامیده نمی‌شود.
- مسیر `analyze_order_flow(depth_events=...)` و `run_context(order_flow_depth_events=...)` به replay متصل شد؛ همچنان shadow-only/read-only.
- تست‌های replay برای gap، ترتیب زمان، pruning، حذف level، mismatch بازار و اتصال run_context افزوده شدند.
- منبع تاریخی کاندید در Hugging Face شناسایی شده، اما هنوز دانلود/schema/timestamp audit نشده و به‌عنوان شواهد تاریخی پروژه ثبت نشده است.


### نتیجه تست موتور replay درس ۸

- Genesis run 46416429769: موفق، 484 passed و 24 skipped.
- ZIP Audit run 46416429602: موفق.
- Foundation run 46416429759 برای نسخهٔ ca1d7ffa در زمان این ثبت هنوز در حال اجرا بود؛ نتیجه نهایی آن را جداگانه ثبت می‌کنیم.
- تست‌های replay شامل update group چندردیفی، anchor filtering، sequence gap، زمان معکوس، حذف سطح، pruning و حفظ shadow-only هستند. هنوز داده تاریخی L2 واقعی در CI استفاده نشده است.


### پیشرفت درس ۸: adapter آرشیو و ممیزی محدودیت‌های L2

- adapter مخصوص schema مستندشدهٔ Goooddy crypto-lob-stream و مسیر `run_context(order_flow_archive)` افزوده شد؛ side معامله از buyer_maker استخراج می‌شود.
- `timestamp_ms` (receive clock) از `exchange_ts` (exchange event clock) جدا نگه داشته شد؛ null برای exchange_ts مجاز و ستون/مقدار نامعتبر fail-closed/partial است.
- Coinbase و Kraken به علت نداشتن update ID واقعی exchange-assigned از مسیر replay ترتیبی رد می‌شوند؛ فقط شش venue دارای sequence واقعی پذیرفته می‌شوند.
- وقتی best bid/ask از مرز پنجره snapshot خارج شود، status برابر `depth_window_exhausted` می‌شود و OFI منتشر نمی‌شود.
- بررسی منبع: دوره Binance BTC/ETH/SOL ژوئن-اوت ۲۰۲۶ در dataset دارای نقص ثبت‌شده است؛ پوشه snapshot BTCUSDT روی شاخه فعلی فقط سه ماه ژوئن-اوت را نشان می‌دهد. فایل خام Parquet در این اجرا دانلود و پردازش نشده؛ پس هنوز آزمون تاریخی L2 واقعی ادعا نمی‌شود.


### ممیزی هشتم درس ۸: اولین replay موفق روی L2 واقعی

- مسیر قبلی Goooddy Binance SOLUSDT به‌دلیل شکاف واقعی بین snapshot anchor و اولین updateها برای اعتبارسنجی مثبت مناسب نبود؛ تست آن حذف شد و کنترل sequence عمداً شل نشد.
- موتور جدید `replay_cryptostruct_orderbook_events` زنجیره opaque `prevEventId → eventId` را در ترتیب اصلی فایل کنترل می‌کند؛ snapshot reset، state=ERROR و future cutoff نیز لحاظ شده‌اند.
- `analyze_cryptostruct_native_archive` header واقعی را می‌خواند، واحد base/quote و multiplier را استخراج می‌کند، inverse/quanto را fail-closed نگه می‌دارد و side معاملات را به aggressor buy/sell تبدیل می‌کند.
- فایل رایگان واقعی Binance Spot ETHUSD در 2026-11-23، instrument ID 2431025، اندازه 15,037,340 bytes و SHA-256 برابر `32fcf1c3dbf81d2b3184692d9f529f7bdc07a377e6edf461c8395bf56b1fdb22` با موفقیت دریافت و پردازش شد.
- روی یک snapshot segment، 500 book update متوالی و سه trade message/fill replay شد؛ buy notional=1019.228105 USD، sell notional=0 USD، OFI best-level=1.3287، best bid=1720.87 و best ask=1721.62؛ status=`available`.
- Real archive workflow run 46422608559 موفق شد (1 passed). Genesis 46422442066: 502 passed, 24 skipped؛ Foundation 46422444065: 326 passed؛ ZIP Audit 46422442245 موفق.
- محدوده شواهد: فقط یک روز و یک نماد spot و 500 update؛ سه معامله برای نتیجه‌گیری آماری کافی نیست. چند روز/چند venue، inverse/quanto، تفکیک cancel از execution و OFI چندسطحی همچنان باقی‌اند.
- **درس ۸ همچنان in_progress و بدون نمره است**؛ grade registry دست‌نخورده و aggregate برابر 9.4 از پنج درس تأییدشده است.


### ممیزی نهم درس ۸: تأیید دومین بازار واقعی

- Hyperliquid BTC Perpetual (instrument 360000، تاریخ 2026-11-23) از فایل واقعی رایگان دانلود و parse شد؛ قرارداد linear با multiplier=1، base=BTC و quote=USDC تأیید شد.
- فایل: 55,681,912 bytes؛ SHA-256=`9dc3d988c87b031c507fe5132fb6384d355de85510bc038b0760a3cf750d3a69`.
- 300 update زنجیره‌ای، 229 trade message و 449 fill پذیرفته شد؛ buy notional=1,522,844.46392 USDC، sell=507,207.30310 USDC، OFI best-level=305.24287، best bid=61290، best ask=61291.
- عمق اولیه snapshot محدود بود؛ در 400 update مرز depth ثبت‌شده exhausted شد. بنابراین prefix معتبر را 300 update نگه داشتیم و مرز snapshot را دور نزدیم.
- همراه با Binance Spot ETHUSD: 500 update، 3 fill، buy=1019.228105 USD، sell=0 USD، OFI=1.3287؛ دو venue و دو نوع قرارداد واقعی اکنون تأیید شده‌اند.
- Genesis 46424384526: 504 passed, 24 skipped؛ ZIP Audit 46424384517 موفق؛ real archive workflow 46424384573 موفق، 2 passed؛ Foundation 46423340582 موفق، 328 passed (آزمون OHLCV/regression، نه L2).
- محدودیت‌ها: تنها یک روز نمونه برای هر venue، prefix محدود، spot trades کم، OFI فقط top-of-book، inverse/quanto پشتیبانی‌نشده و cancellation از execution تفکیک نشده.
- **Lesson 8 در آن مرحله in_progress و بدون نمره بود**؛ وضعیت نهایی آن در ممیزی زیر به‌روزرسانی شده است.


## ثبت نهایی درس ۸ و aggregate به‌روز — ۳۰ نوامبر ۲۰۲۶

- اجرای نهایی روی commit `6109df32c04a7eda6b155abf041151d9610a718e`: Genesis **512 passed, 24 skipped** (run `46425601651`)، CryptoStruct native L2 **2 passed** (run `46425601662`)، Foundation **336 passed** (run `46425601741`) و ZIP Audit موفق (run `46425601683`). هر چهار workflow موفق‌اند.
- دو آرشیو واقعی CryptoStruct، Binance Spot ETHUSD و Hyperliquid BTC perpetual، با زنجیرهٔ رویداد و مشخصات بازار replay شدند. انتساب execution فقط در تطبیق دقیق timestamp/price/consumed-side به‌عنوان candidate گزارش می‌شود؛ duplicate/conflicting fill IDs کنترل شده‌اند و هیچ ادعای causal proof یا cancellation inference وجود ندارد.
- درس ۸: **approved، نمره ۹/۱۰**؛ بدون باگ شناخته‌شده و مانع باز در محدودهٔ تعریف‌شده. یک امتیاز به دلیل محدودیت OFI به top-of-book و محدودبودن آرشیوها به یک روز/prefix از هر venue کسر شد.
- aggregate تأییدشدهٔ درس‌های ۳ تا ۸: **۹٫۳۳ از ۱۰**، برابر `(10 + 9 + 9 + 10 + 9 + 9) / 6`. شش درس approved؛ ۵۸ درس دیگر ungraded و خارج از مخرج هستند، نه صفر.
- تمام مسیرها همچنان SHADOW_ONLY/read-only هستند؛ هیچ feed زنده یا سفارش واقعی فعال نشده است. نمره کیفیت پیاده‌سازی/ممیزی است، نه دقت پیش‌بینی یا سودآوری.


## ثبت نهایی درس ۹ و aggregate — ۳۰ نوامبر ۲۰۲۶

- درس ۹ (Funding، Open Interest و Liquidations) تکمیل و با نمرهٔ **۹/۱۰ approved** شد. پیاده‌سازی شامل قرارداد دقیق هویت بازار/واحدها، funding فعلی و پیش‌بینی‌شده با interval، تغییر OI فقط در واحد و قرارداد یکسان، deduplication رخداد liquidation، حفظ bankruptcy price و side خام بدون حدس Long/Short، و کنترل زنجیرهٔ زمانی هر سه stream است.
- دو آرشیو کامل native واقعی BTCUSDT perpetual در تاریخ 2026-11-23، از Bybit و Binance USDT-M دانلود و replay شدند:
  - Bybit instrument 2449، فایل 489,304,181 bytes، SHA-256=d7a87003c12761823f938058b3267e720627ec6257cbf91404a9b3bb950b4ed7.
  - Binance USDT-M instrument 67824، فایل 2,709,289,341 bytes، SHA-256=85ea47c8ce071a70304265989786dc95173f990ae0c49e133ab0545e612b350f.
- در هر دو venue سه stream funding/liquidations/OI موجود بود؛ زنجیرهٔ هر سه stream بدون gap، event state error صفر و رکورد ردشده صفر بود. هر دو replay با status=available تمام شدند.
- نتیجه CI روی commit dfbbd533c25158d87498b90e88d142d3fc6e6aee: Genesis run 46437748510 با **528 passed, 24 skipped**؛ Foundation run 46437748727 با **351 passed**؛ ZIP Audit run 46437748638 موفق؛ آزمون آرشیو مشتقات واقعی run 46437748447 با **2 passed**؛ regression آرشیو L2 درس ۸ run 46437748468 با **2 passed**.
- نمرهٔ ۹/۱۰ به دلیل محدودیت پوشش تاریخی به یک روز و نداشتن اعتبارسنجی چندروزه/چند رژیم بازار است. کد raw liquidation side به Long/Short تبدیل نمی‌شود و completeness کل بازار از یک منبع فرض نمی‌شود.
- aggregate درس‌های تأییدشدهٔ ۳ تا ۹ برابر **9.29 از 10** ((10+9+9+10+9+9+9)/7) است. هفت درس approved و **۵۷ درس** دیگر ungraded و خارج از مخرج هستند، نه صفر.
- درس ۹ فقط sidecar زمینهٔ بازار است؛ به Genesis امتیاز جهت‌دار، سیگنال مستقل یا سفارش نمی‌دهد. تمام رفتارها SHADOW_ONLY/read-only هستند؛ هیچ live feed، WebSocket، polling، تغییر Radar یا سفارش واقعی فعال نشده است.


### شروع ممیزی درس ۱۰ — پهنای بازار — ۳۰ نوامبر ۲۰۲۶

- پس از تأیید درس ۹ با نمره ۹/۱۰ و aggregate برابر ۹٫۲۹، کار روی درس ۱۰ آغاز شد.
- کد موجود `analyze_market_breadth` و اتصال آن در `run_context` بررسی شد؛ تست‌های breadth از قبل شامل snapshot مشترک، listed membership، future availability، duplicate symbol، نبود BTC/decliner و metadata completeness بودند.
- یک فرض زمانی ناایمن شناسایی و اصلاح شد: قبلاً در نبود `available_at_ms` زمان snapshot به‌عنوان زمان دسترسی فرض می‌شد. اکنون نبود این فیلد اجازهٔ محاسبهٔ توصیفی را می‌دهد، اما هرگز universe را complete نمی‌کند و BTC dominance را فعال نمی‌کند.
- تست‌های جدید برای availability گمشده/نامعتبر و اتصال واقعی lesson 10 به sidecar read-only اضافه شدند.
- Commitهای این مرحله: `8cd39503ee690190980d0752e782d2e0b1c4e0fe` (اصلاح هسته) و `6791f07d928caa48b5011ab7958b4b16af6ed0c2` (تست‌ها).
- **CI این تغییرات باید تأیید شود؛ نمره‌ای برای درس ۱۰ ثبت نشده است.** برای تأیید کامل، آرشیو تاریخی قابل بازتولید از universe و membership همان تاریخ لازم است؛ snapshotهای فعلی یا fixtureها برای ادعای پهنای تاریخی کافی نیستند.
- Genesis همچنان SHADOW_ONLY/read-only است؛ نمره و verdict نهایی null/NOT_EVALUATED و Radar بدون تغییر می‌ماند.


### به‌روزرسانی CI درس ۱۰ — ۳۰ نوامبر ۲۰۲۶

- Commit کد/تست: `65cb400d874f14e6e55dce85463c53b3ed2e2990`.
- Genesis run `46441002106`: **534 passed, 24 skipped**؛ Foundation run `46441002021`: **356 passed**؛ ZIP Audit run `46441002151`: success؛ regression L2 درس ۸ run `46441002071`: success.
- در درس ۱۰ نبود `available_at_ms` دیگر به‌صورت ضمنی برابر timestamp snapshot فرض نمی‌شود. زمان دسترسی باید صریح، معتبر، غیرآینده و بزرگ‌تر یا مساوی زمان snapshot باشد؛ metadata کل universe نیز باید بعد از snapshot و قبل/در زمان observation منتشر شده باشد.
- درس ۱۰ هنوز **بدون نمره** است؛ تست‌های CI fixture-based هستند و جایگزین آرشیو واقعی universe تاریخی نیستند.
- میانگین هفت درس تأییدشدهٔ ۳ تا ۹ همچنان **9.29/10** است.


## ثبت نهایی درس ۱۰ و به‌روزرسانی aggregate — ۳۰ نوامبر ۲۰۲۶

- درس ۱۰ (Market Breadth) با نمرهٔ **۹/۱۰ approved** شد.
- آزمون واقعی Binance Vision تمام ۳٬۷۶۹ symbol-prefix آرشیو را در ۴ صفحه پیمایش کرد؛ از ۷۸۸ prefix با پسوند USDT، تعداد ۵۲۶ جفت دارای آرشیو روز جاری و روز قبل با checksum معتبر بودند.
- نتیجهٔ snapshot روز 2026-11-23: ۳۷۵ advancers، ۱۴۵ decliners، ۶ unchanged، A/D ratio=2.5862، median return=+1.3972%، BTCUSDT return=−0.0002448% و relative breadth=+1.39745 واحد درصد. BTC dominance به علت نبود market cap برابر null ماند.
- CI: Genesis run 46442035725 با 535 passed/24 skipped؛ Foundation run 46442035722 با 357 passed؛ ZIP Audit run 46442129756 موفق؛ real archive run 46442129551 با 1 passed؛ index probe run 46441582583 با 2 passed.
- محدودیت یک روز/یک venue، تعریف universe بر مبنای دو کندل متوالی، نبود market-cap و نبود A/D Line چندروزه ثبت شد؛ هیچ‌کدام با دادهٔ ساختگی پوشانده نشدند.
- aggregate درس‌های approved از ۳ تا ۱۰ برابر **9.25 از 10** است: (10+9+9+10+9+9+9+9)/8. هشت درس approved و **۵۶ درس** دیگر ungraded و خارج از مخرج‌اند، نه صفر.
- درس ۱۰ در run_context به‌صورت SHADOW_ONLY/read-only باقی می‌ماند؛ امتیاز نهایی Genesis و verdict معاملاتی ایجاد نمی‌کند و Radar/سفارش‌ها را تغییر نمی‌دهد.


## ثبت نهایی درس ۱۱ و به‌روزرسانی aggregate — ۳۰ نوامبر ۲۰۲۶

- درس ۱۱ (Market Correlation) با نمرهٔ **۹/۱۰ approved** شد.
- اتصال مستقل در run_advanced و run_full_genesis_evidence تأیید شد؛ lesson 11 در lesson_11_to_15.lessons منتشر می‌شود و read-only باقی می‌ماند.
- آرشیوهای ماهانهٔ Binance Spot برای BTCUSDT و ETHUSDT، از 2026-07 تا 2026-10، با checksum بررسی شدند. تعداد ۹۲ بازده روزانهٔ مشترک، Pearson=0.886118، beta=1.229759 و rolling Pearsonهای 30/60/90 به‌ترتیب 0.950131، 0.929673 و 0.886188 به‌دست آمد؛ missing join صفر بود.
- CI: Genesis run 46443511548 با 543 passed/24 skipped؛ ZIP Audit run 46443511586 موفق؛ real archive run 46443511423 با 1 passed؛ Foundation regression run 46442035722 با 357 passed.
- محدودیت دو دارایی، یک venue، یک quote، یک timeframe و یک بازهٔ ۹۲ مشاهده‌ای ثبت شد؛ Spearman، residual correlation، tail dependence و multiple-comparison control هنوز خارج از دامنه‌اند.
- aggregate درس‌های approved از ۳ تا ۱۱ برابر **9.22 از 10** است: (10+9+9+10+9+9+9+9+9)/9. ۹ درس approved و **۵۵ درس** دیگر ungraded و خارج از مخرج‌اند، نه صفر.
- خروجی درس ۱۱ فقط dependency evidence توصیفی است؛ causality یا independence ادعا نمی‌کند، score نمی‌سازد، Radar را تغییر نمی‌دهد و سفارش واقعی فعال نمی‌کند.


## ممیزی اجرایی و تأیید درس ۱۲ — ۳۰ نوامبر ۲۰۲۶

- پیاده‌سازی `synthesize_market_regime` تقویت شد: freshness و chronology، زمان آینده/کهنه، سلامت interval و look-ahead، کامل بودن universe نقطه‌درزمان و سازگاری شمارش advancers/decliners/unchanged کنترل می‌شوند.
- ساختار درس ۵ و پهنای بازار درس ۱۰ تنها مبنای برچسب هم‌زمانی جهت‌دار هستند. رژیم نوسان درس ۶ زمینهٔ ریسک است و همبستگی درس ۱۱ فقط context وابستگی/خوشه‌بندی است؛ هیچ‌کدام رأی جهت‌دار یا سهم امتیاز مستقل اضافه نمی‌کنند.
- خروجی درس ۱۲ همیشه `score=null` و `directional_vote=false` دارد؛ سیاست جلوگیری از دوباره‌شماری: `references_only_no_second_score_contribution`.
- تست‌های منفی و مرزی شامل breadth منفی/بولی/اعشاری/ناسازگار، universe ناقص، دادهٔ آینده/کهنه، ساختار ناایمن، integrity نامعتبر نوسان، استقلال جهت از نوسان/همبستگی و اتصال full-runner اضافه شدند.
- replay تاریخی روی آرشیوهای ماهانهٔ checksum-verified Binance Spot برای BTCUSDT و ETHUSDT، بازهٔ روزانهٔ سال ۲۰۲۳، در دو cutoff (حدود ۷۰٪ تاریخچه و کل تاریخچه) انجام شد. هر مرحله فقط prefix در دسترس تا همان زمان را دریافت کرد؛ خروجی ۳ جزء معتبر داشت و بدون score/vote باقی ماند. این آزمون، کل بازار را نمایندگی نمی‌کند.
- Genesis CI روی merge commit `9235045b28a490a17e68e20ccbea93567b61233d`: run `46454032937` موفق، **553 passed, 24 skipped**.
- Foundation و replay تاریخی: run `46454032953` موفق، **358 passed**.
- ZIP Audit: run `46454032872` موفق.
- آزمون آرشیو واقعی درس ۱۱ که context وابستگی درس ۱۲ را پوشش می‌دهد: run `46454032903` موفق.
- **درس ۱۲ تأیید شد: ۹ از ۱۰.** یک امتیاز بابت محدود بودن اعتبارسنجی breadth تاریخی به universe دو دارایی و نبود HMM/regime persistence چندsnapshot کسر شد. این نمره کیفیت پیاده‌سازی و ممیزی است؛ نمرهٔ بازار، احتمال سود یا سیگنال معامله نیست.
- میانگین رسمی درس‌های تأییدشدهٔ ۳ تا ۱۲ اکنون **9.20 از 10** است: ۱۰ درس approved و **۵۴ درس** بدون نمره؛ درس‌های بدون نمره صفر محسوب نمی‌شوند.
- اصل ورودی دوگانه نیز ثبت شد: Radar و دارایی انتخاب‌شده توسط کاربر در بخش «تحلیل» باید از موتور و معیار مشترک عبور کنند و منشأ ورودی مشخص باشد. اتصال end-to-end رابط/API تحلیل دستی هنوز اثبات نشده و به‌عنوان blocker عملیاتی پنهان نشده است.
- حالت SHADOW_ONLY/read-only حفظ شد؛ سفارش واقعی خاموش است و عضویت، ترتیب و رتبهٔ Radar تغییر نمی‌کنند. هیچ منبع زنده‌ای فعال یا متصل نشد.


## تأیید درس ۱۳ — فشار نقدشوندگی و جریان سرمایه (۳۰ نوامبر ۲۰۲۶)

- درس ۱۳ در `backend/learning/storm_genesis_advanced.py` تکمیل و به runner درس‌های ۱۱ تا ۱۵ متصل شد.
- کنترل‌های جدید شامل timestamp/available_at، رد داده آینده و stale، ترتیب زمانی، صحت عددی و overflow، gap segmentation، reset شدن baseline و persistence بعد از gap، freshness مستقل جریان انتقال و dedup در scope منبع+event ID هستند.
- آرشیو واقعی Binance USD-M BTCUSDT bookDepth روز 2024-03-01 در CI دانلود و SHA-256 آن از sidecar رسمی CHECKSUM تأیید شد. replay روی باندهای ±۱٪ انجام شد و زمان Last-Modified فایل به‌عنوان زمان محافظه‌کارانهٔ دسترسی استفاده شد.
- این آرشیو depth/notional در باند درصدی قیمت می‌دهد، نه raw per-level L2 یا best bid/ask؛ بنابراین spread_bps و combined spread-depth stress عمداً null/unknown باقی می‌مانند. هیچ spreadی از کندل یا دادهٔ عمق حدس زده نمی‌شود.
- جریان transfer از order flow جداست؛ event ID در scope منبع یکتا محسوب می‌شود. اصالت transfer feed و مالکیت واقعی برچسب‌های آدرس در این درس اثبات نشده‌اند.
- Genesis CI run `46459928339`: **566 passed, 24 skipped**.
- Foundation/archive CI run `46459928287`: **360 passed** و checksum آرشیو BookDepth موفق.
- ZIP audit پس از merge روی main run `46460178035`: موفق.
- Lesson 11 correlation regression پس از merge روی main run `46460177700`: موفق.
- **درس ۱۳ تأیید شد: ۹ از ۱۰.** یک امتیاز بابت محدودیت دادهٔ تاریخی به عمق باندی یک نماد/venue/روز و نبود آرشیو transfer-flow مستقل و spread خام کسر شد. نمره، کیفیت پیاده‌سازی و ممیزی است؛ نه جهت بازار، احتمال سود یا توصیهٔ معامله.
- میانگین رسمی درس‌های تأییدشدهٔ ۳ تا ۱۳ برابر **9.18 از 10** است: ۱۱ درس approved و **۵۳ درس** ungraded و خارج از مخرج؛ درس بدون نمره صفر محسوب نمی‌شود.
- SHADOW_ONLY/read-only برقرار است؛ سفارش واقعی، دادهٔ زنده و تغییر رتبه/ترتیب/عضویت Radar فعال نشده‌اند.


## تکمیل و تأیید درس ۲۷ — ۲ دسامبر ۲۰۲۶

- ایراد جهت‌دهی اصلاح شد: خوشه‌بندی نوسان بالا دیگر `contradicts` یا رأی نزولی تولید نمی‌کند؛ خروجی درس همیشه `stance=neutral` است و فقط `high_volatility_risk_flag` را به‌عنوان زمینهٔ ریسک گزارش می‌کند.
- اعتبارسنجی هویت هر ردیف: اگر `source_id` یا `instrument_id` در ردیف ارائه شود، باید با Policy منطبق باشد؛ شناسهٔ تکراری، timestamp تکراری، زمان آینده، شکاف interval، تاریخچهٔ ناکافی و دادهٔ کهنه کنترل می‌شوند.
- اتصال عملیاتی داخل `run_full_genesis_evidence` تأیید شد؛ درس ۲۷ در `lesson_26_to_29`، consensus domain و ممیزی درس ۳۰ ظاهر می‌شود. تست یکپارچه ثابت کرد high volatility به‌اشتباه به رأی نزولی تبدیل نمی‌شود.
- بازپخش آرشیو واقعی Binance Spot با checksum رسمی: BTCUSDT و ETHUSDT، روزانه، ۲۰۲۲ تا ۲۰۲۴؛ برای هر نماد ۱٬۰۹۵ بازده روزانه از ۱٬۰۹۶ کندل بسته استخراج شد.
- GitHub Actions تاریخی: run `46764058201` — **15 passed**.
- GitHub Actions یکپارچگی Genesis: run `46764709718` — **584 passed, 24 skipped**.
- ZIP audit: run `46764709606` — success.
- نمرهٔ کیفیت پیاده‌سازی درس ۲۷: **۹ از ۱۰**؛ یک امتیاز به‌دلیل محدود بودن آرشیو واقعی به دو نماد، یک venue و یک تایم‌فریم کسر شد. این نمره به معنی دقت پیش‌بینی یا سودآوری نیست.
- دفتر نمرات به‌روزرسانی شد: ۱۳ درس تأییدشده، میانگین کیفیت پیاده‌سازی **۹٫۰۸ از ۱۰**؛ درس‌های ناتمام همچنان از میانگین حذف می‌شوند، نه اینکه صفر محسوب شوند.
- حالت SHADOW_ONLY، عدم ارسال سفارش، عدم تغییر رتبه/ترتیب Radar و `genesis_score=null` حفظ شده است.

## تکمیل و تأیید درس ۲۸ — قدرت نسبی مقطعی — ۲ دسامبر ۲۰۲۶

- ایراد اصلی نسخهٔ قبلی برطرف شد: `survivorship_controlled=true` که صرفاً از سوی فراخواننده فرستاده می‌شد دیگر مدرک محسوب نمی‌شود. ورودی باید manifest گروه تاریخی با شناسه، منبع، مدرک، snapshot، زمان دسترس‌پذیری، فهرست اعضا، تعداد اعضا، قاعدهٔ عضویت و attestation کامل بودن داشته باشد.
- تطابق دقیق فهرست manifest با تمام ردیف‌های مشاهده‌شده کنترل می‌شود: عضو جاافتاده، عضو خارج از گروه، ردیف تکراری، شناسهٔ مدرک تکراری، snapshot ناهماهنگ و زمان انتشار آینده یا نامعتبر اجازهٔ رأی نمی‌دهند.
- بازده‌ها باید دقیقاً از یک بازهٔ زمانی مشترک محاسبه شده باشند؛ شروع/پایان هر ردیف با policy تطبیق داده می‌شود. زمان انتشار manifest نباید پیش از snapshot باشد. بازده ناممکن برای قیمت نقدی (≤−۱۰۰٪) رد می‌شود و محاسبهٔ میانه در ورودی‌های عددی بسیار بزرگ نیز از overflow محافظت می‌شود.
- قدرت نسبی به‌صورت `candidate_return_pct - peer_median_return_pct` محاسبه می‌شود. رأی فقط توصیفی است: `supports`، `contradicts` یا `neutral`. هیچ امتیاز معامله‌ای یا پیش‌بینی سود تولید نمی‌شود.
- محدودیت اعتماد منبع آشکار ثبت می‌شود: manifest از نظر ساختاری و پوشش cohort کنترل شده، اما امضای رمزنگاری‌شده/اصالت مستقل منبع بررسی نشده است. خروجی `source_attestation_cryptographically_authenticated=false` و `full_historical_listing_universe_independently_proven=false` دارد؛ SHA-256 فقط امکان بازسازی و مقایسهٔ manifest را فراهم می‌کند.
- اتصال در `run_full_genesis_evidence` تست شد؛ درس ۲۸ وارد `lesson_26_to_29.lessons["28"]` می‌شود و در جریان اصلی Genesis ارزیابی می‌گردد. این مسیر همچنان `SHADOW_ONLY` است و هیچ عضویت/ترتیب/رتبهٔ Radar یا سفارش واقعی را تغییر نمی‌دهد.
- تست یکپارچه تأیید کرد رأی درس ۲۸ به دامنهٔ `cross_sectional_strength` در هماهنگ‌کنندهٔ درس ۲۵ نیز می‌رسد. `score=null` باقی می‌ماند؛ تا زمانی که کالیبراسیون عددی جداگانه با آزمون out-of-sample تأیید نشود، عدد معاملاتی ۱ تا ۱۰ جعل نمی‌شود.
- آزمون آرشیو واقعی Binance Vision: ۳٬۷۷۳ prefix در ۴ صفحهٔ S3 پیمایش شد؛ ۷۹۲ prefix با پسوند USDT یافت شد. تعداد ۵۲۶ نماد آرشیو روزانهٔ checksum-verified برای ۲۲ و ۲۳ نوامبر ۲۰۲۶ داشتند؛ ۲۶۶ نماد آرشیو روز snapshot نداشتند و وارد cohort نشدند. گروه ۵۲۶ عضوی با بازده‌های روزانهٔ هم‌بازه replay شد.
- نمونهٔ تاریخی BTCUSDT در برابر ۵۲۵ peer: بازده BTC برابر حدود −۰٫۰۰۰۲۴۵٪، میانهٔ peer برابر حدود +۱٫۳۹۸۶۰۱٪ و قدرت نسبی حدود **−۱٫۳۹۸۸۴۶ واحد درصد** بود؛ رأی تاریخی توصیفی `contradicts` ثبت شد. این فقط نتیجهٔ همان snapshot است، نه توصیه یا پیش‌بینی معامله.
- Foundation CI run `46814048675`: **412 passed**؛ Genesis CI run `46814048716`: **592 passed, 24 skipped**؛ بازپخش آرشیو واقعی درس ۲۸ run `46814626690`: **1 passed**؛ ZIP Audit run `46814626585`: موفق؛ regression تاریخی درس ۲۷ run `46814048710`: **22 passed**.
- **درس ۲۸ تأیید شد: ۹ از ۱۰** برای کیفیت پیاده‌سازی و ممیزی. یک امتیاز به‌خاطر نبود احراز رمزنگاری‌شدهٔ attestation و محدودیت پوشش آرشیو به یک venue، یک snapshot روزانه و cohort قابل مشاهده کسر شد. این نمره، دقت پیش‌بینی یا سودآوری نیست.
- ایراد ثبتی درس ۲۷ هم اصلاح شد: run معتبر Foundation به رکورد آن اضافه شد تا در محاسبهٔ رسمی curriculum grading واقعاً eligible باشد؛ پیش از این، validator رسمی به علت نبودن Foundation آن را کنار می‌گذاشت.
- میانگین رسمی ۱۴ درس تأییدشده اکنون **۹٫۰۷ از ۱۰** است؛ درس‌های دارای نمره ۳ تا ۱۴ و ۲۷ تا ۲۸ هستند. ۵۰ درس باقی‌مانده بدون نمره و خارج از مخرج‌اند، نه صفر.
- حالت `SHADOW_ONLY/read-only`، `genesis_score=null` و `verdict=UNKNOWN` حفظ شده است. این تأیید به معنی فعال شدن معامله یا اتصال زنده نیست.


## پیشرفت فنی درس ۲۹ — ریسک تمرکز مواجهه — ۲ دسامبر ۲۰۲۶

- ممیزی نشان داد نسخهٔ قبلی فقط مجموع وزن و HHI را محاسبه می‌کرد، اما زمان snapshot، سن داده، تطابق منبع ردیف‌ها و سازگاری عضویت یک instrument در risk bucketها را کنترل نمی‌کرد. همچنین تمرکز بالا را با stance=contradicts به رأی جهت‌دار منفی تبدیل می‌کرد؛ این از نظر معنایی غلط بود، چون تمرکز ریسک به‌تنهایی نزولی بودن قیمت را ثابت نمی‌کند.
- پیاده‌سازی اصلاح شد: منبع و زمان snapshot/available_at/max_age در Policy الزامی است؛ ردیف‌های دارای metadata صریح در صورت mismatch رد می‌شوند؛ metadata اختیاریِ malformed دیگر بی‌صدا نادیده گرفته نمی‌شود؛ شناسه‌های تکراری و شواهد تکراری، منبع ناسازگار، snapshot ترکیبی، وزن منفی/boolean/غیرمتناهی/بیش‌ازیک، over-allocation و instrument با چند bucket رد می‌شوند.
- محاسبه با math.fsum انجام می‌شود. وزن خام bucket، سهم bucket از کل وزن تخصیص‌یافته، HHI، بزرگ‌ترین bucket، تعداد مؤثر bucketها و وزن تخصیص‌نیافته جداگانه گزارش می‌شوند. thresholdها دقیقاً بر سهم از وزن تخصیص‌یافته اعمال می‌شوند. اگر همهٔ وزن‌ها صفر باشند، HHI و سهم بزرگ‌ترین bucket null می‌مانند؛ صفر تمرکز جعل نمی‌شود.
- خروجی تمرکز بالا یا پایین همیشه context ریسک است: stance=neutral، directional_vote=false و risk_context_only=true. دو محدودیت اعتماد نیز صریح‌اند: اصالت رمزنگاری‌شدهٔ snapshot و صحت مستقل طبقه‌بندی bucket اثبات نشده است. Radar و سفارش واقعی تغییر نمی‌کنند.
- اتصال run_full_genesis_evidence و عبور Lesson 29 از lesson_26_to_29 به Consensus و ممیزی نهایی درس ۳۰ با تست یکپارچه بررسی شد. دامنهٔ candidate_exposure_risk درس ۲۹ را به‌عنوان context خنثی پوشش می‌دهد، نه رأی SHORT.
- Genesis CI روی commit 7b5815510675fd5ce654d1d46542a7cc6f6a1948: run 46816098858 موفق، **602 passed, 24 skipped**؛ Foundation CI run 46816098918 موفق، **421 passed**؛ ZIP Audit روی همین commit run 46816099050 موفق.
- در درخت فعلی مخزن هیچ آرشیو قابل‌تأیید از snapshot واقعی وزن پرتفوی و طبقه‌بندی risk bucketها وجود ندارد. کندل یا دادهٔ بازار Binance جایگزین وزن‌های واقعی تخصیص پرتفوی نیست؛ بنابراین تست تاریخی Lesson 29 را جعل یا با دادهٔ نامرتبط پر نکردیم.
- **وضعیت درس ۲۹: پیاده‌سازی و تست نرم‌افزاری انجام شده؛ تأیید تاریخی و نمرهٔ رسمی هنوز معلق است.** تا دریافت snapshotهای واقعی و قابل‌ممیزی، این درس ungraded باقی می‌ماند و وارد میانگین رسمی نمی‌شود.
- SHADOW_ONLY/read-only، genesis_score=null، verdict=UNKNOWN، عدم تأثیر بر رتبه/ترتیب/عضویت Radar و عدم ارسال سفارش واقعی حفظ شده‌اند.

## پیشرفت فنی درس ۳۰ — ممیزی نهایی یکپارچگی درس‌های ۱ تا ۲۹ — ۲ دسامبر ۲۰۲۶

- ممیزی نسخهٔ قبلی فقط status و overlap را می‌دید و ادعای provenance audit کامل نبود: زمان مشاهده/دسترسی، منبع، اختلاف metadata بین wrapper و result و شناسه‌های malformed را کنترل نمی‌کرد.
- ممیزی اصلاح شد: هر یک از درس‌های ۱ تا ۲۹ باید حاضر باشد؛ wrapper نامعتبر از درس مفقود جدا می‌شود؛ status wrapper و result باید برابر باشد؛ source ID معتبر و زمان‌های observed/available باید حاضر و سازگار باشند و شرط observed_at_ms <= available_at_ms <= audit_observed_at_ms را رعایت کنند.
- source IDهای تکراری در یک فهرست، event/evidence IDهای malformed یا تکراری درون درس، و checkpoint درس ۲۰ که نقش/پرچم non-voting را رعایت نکند رد می‌شوند. overlap شناسهٔ شواهد یا رویداد میان دو درس جداگانه گزارش و تا زمان dedup مانع عبور Gate می‌شود.
- Gate فقط با پوشش کامل، status معتبر و available، provenance قابل‌بررسی برای همهٔ درس‌ها، آموزش و مشاهدهٔ معتبر کندل روز قبل، نبود overlap و checkpoint غیررأی‌دهندهٔ درس ۲۰ عبور می‌کند. در غیر این صورت reason code دقیق و فهرست درس‌های مسدودکننده منتشر می‌شود.
- تست‌های منفی و مرزی برای missing lesson، malformed wrapper، status conflict، timestamp مفقود/آینده/متناقض، source ID تکراری، event/evidence overlap، شناسهٔ تکراری درون یک درس و checkpoint رأی‌دهنده اضافه شدند.
- Genesis CI روی commit 5318c3d3ad14523ba0335c188547f138d569dc39: run 46816714480 موفق، 606 passed, 24 skipped. ZIP Audit run 46816714502 موفق. Foundation regression در زمان ثبت این گزارش هنوز در حال اجراست.
- وضعیت درس ۳۰: پیاده‌سازی، تست و قرارداد مستند شده‌اند؛ نمرهٔ رسمی و عبور واقعی end-to-end تا زمانی که تمام upstreamها provenance معتبر و بدون overlap تحویل دهند، ثبت نمی‌شود. این درس هیچ رأی مستقل یا امتیاز معاملاتی تولید نمی‌کند.
- حالت SHADOW_ONLY/read-only، genesis_score=null، verdict=UNKNOWN و خاموش بودن سفارش و side-effectهای Radar بدون تغییر باقی مانده‌اند.

## پیشرفت فنی درس ۳۲ — ریسک دنبالهٔ نزولی و Expected Shortfall — ۲ دسامبر ۲۰۲۶

- ورودی‌های درس ۳۲ سخت‌سازی شد: timestamp تکراری/آینده، زمان دسترسی ناسازگار، شناسهٔ شواهد تکراری یا malformed، منبع و instrument ناسازگار و بازده ساده کمتر از ‎-100٪ رد می‌شوند. خطای یک ردیف با شناسهٔ دقیق گزارش می‌شود و به محاسبهٔ معتبر تبدیل نمی‌شود.
- VaR تاریخی و Expected Shortfall از توزیع بازده‌های تاریخی محاسبه می‌شوند؛ خروجی صریحاً تاریخی است و forecast یا Genesis score تولید نمی‌کند.
- نکتهٔ معنایی مهم اصلاح شد: عبور Expected Shortfall از حد ریسک، به‌تنهایی سیگنال SHORT یا رأی جهت‌دار نیست. خروجی Lesson 32 اکنون `stance=neutral`، `risk_context_only=true` و `directional_vote=false` می‌دهد و وضعیت نقض حد ریسک را جداگانه در `risk_limit_exceeded` ثبت می‌کند.
- تست تاریخی با آرشیو روزانهٔ Binance Spot BTCUSDT مربوط به ۲۰۲۴-۰۳ و checksum رسمی اجرا شد. آرشیو: SHA256 `f7cd4fcafe79d1fac0c830d5fe152f7b3b9100e7c97e40352188766388af0ae0`؛ تعداد بازده‌ها ۳۰؛ سطح اطمینان ۹۵٪؛ Historical VaR برابر ‎-6.6256٪ و Expected Shortfall برابر ‎-7.5079٪ (۲ مشاهده در tail). این یک replay تاریخی یک‌ماهه است، نه اثبات پیش‌بینی‌پذیری یا سودآوری.
- CI: Genesis Tests run `46837091183` موفق، **613 passed, 24 skipped**؛ Lesson 32 Historical Replay run `46837091126` موفق، **26 passed**. Genesis Foundation run `46836826801` موفق، **450 passed, 2 skipped**. این گزارش فقط به همین runها استناد می‌کند.
- **وضعیت درس ۳۲: پیاده‌سازی و تست نرم‌افزاری و replay تاریخی انجام شد؛ نمرهٔ رسمی و ادعای کالیبراسیون/توان پیش‌بینی ثبت نمی‌شود.** این درس فقط context ریسک است و به‌تنهایی جهت معامله تعیین نمی‌کند.
- SHADOW_ONLY/read-only، `genesis_score=null`، `verdict=UNKNOWN` و غیرفعال بودن سفارش واقعی حفظ شده‌اند.


### تکمیل ممیزی تکمیلی درس ۳۲ — ۲ دسامبر ۲۰۲۶

- قرارداد آماری خروجی شفاف‌تر شد: روش محاسبه با عنوان `empirical_nearest_rank_left_tail` اعلام می‌شود و `tail_fraction` کنار تعداد مشاهدات دنباله گزارش می‌شود؛ از این رو مقدار VaR/ES به‌عنوان quantile پیوسته یا برآورد پارامتریک معرفی نمی‌شود.
- منشأ شناسهٔ شواهد نیز دیگر مبهم نیست: برای ردیف‌های بدون `evidence_id`، شناسهٔ مشتق‌شده از source + instrument + timestamp ساخته می‌شود، اما تعداد آن و حالت `evidence_identity_mode` جداگانه گزارش می‌شوند. شناسهٔ مشتق‌شده، attestation یا احراز مستقل منبع نیست.
- replay تاریخی سخت‌گیرانه‌تر شد: آرشیو باید یک CSV داشته باشد؛ کندل‌ها باید مرتب، یکتا و روزانهٔ پیوسته باشند؛ close_time خام Binance باید دقیقاً یک میلی‌ثانیه قبل از انتهای بازه باشد؛ قیمت بسته‌شدن باید مثبت باشد. بنابراین شکاف یا کندل تکراری در نمونهٔ تاریخی دیگر بی‌صدا به بازده تبدیل نمی‌شود.
- تست‌های جدید rounding دنباله، VaR/ES تجربی، هویت شواهد صریح/مشتق‌شده و replay روزانهٔ پیوسته را پوشش می‌دهند.
- روی commit `55ab16aa53afa6004c548ccb41c749ebb1ad0587`: Genesis Tests run `46845323663` موفق، **615 passed, 24 skipped**؛ Lesson 32 Historical Replay run `46845323696` موفق، **28 passed**؛ ZIP Audit run `46845323692` موفق.
- همان آرشیو checksum-verified BTCUSDT مارس ۲۰۲۴ با ۳۰ بازده روزانه بازپخش شد: Historical VaR ‎-6.6256179٪، Expected Shortfall ‎-7.5078917٪، tail count=2. این آمار صرفاً توصیف همان پنجرهٔ تاریخی محدود است.
- **درس ۳۲ از نظر پیاده‌سازی، کنترل ورودی، قرارداد آماری، provenance و تست تاریخی تکمیل فنی شد؛ نمرهٔ رسمی هنوز ثبت نشده است.** برای نمره‌دهی، replay گسترده‌تر و ارزیابی خارج از نمونه لازم است. این درس همچنان غیرجهت‌دار است و score یا پیش‌بینی تولید نمی‌کند.
- `SHADOW_ONLY/read-only`، `genesis_score=null`، `verdict=UNKNOWN` و غیرفعال بودن سفارش واقعی حفظ شده‌اند.


### اتصال runner و ممیزی نهایی تکمیلی درس ۳۲ — ۲ دسامبر ۲۰۲۶

- تست یکپارچهٔ جدید مسیر `run_lessons_31_to_35` را با دادهٔ بازده تاریخی SOL-USDT اجرا کرد و تأیید کرد خروجی Lesson 32 در `lessons["32"]` حاضر است، instrument درست را نگه می‌دارد، فقط context ریسک می‌دهد و score/رأی جهت‌دار/سفارش تولید نمی‌کند. تست ورودی خالی نیز حالا وضعیت Lesson 32 را صریحاً کنترل می‌کند.
- روی commit `8fcbe05661d3b1607d10e3c5d0701c58b475a4e0`: Genesis Tests run `46845481225` موفق، **616 passed, 24 skipped**؛ Lesson 32 Historical Replay run `46845481302` موفق، **29 passed**؛ ZIP Audit run `46845481369` موفق. Foundation run `46845481233` هنگام ثبت این سطرها هنوز در حال اجرا بود و در شمار موفقیت‌ها لحاظ نشده است.
- این مرحله تأیید می‌کند Lesson 32 در runner مخصوص درس‌های ۳۱ تا ۳۵ اجرا می‌شود؛ اما این به‌تنهایی اثبات اتصال به همهٔ مسیرهای اصلی برنامه یا اجرای زندهٔ Genesis نیست.



## ممیزی تکمیلی درس ۳۳ — سلامت Peg استیبل‌کوین — ۲ دسامبر ۲۰۲۶

- محاسبهٔ میانهٔ قیمت، انحراف از هدف Peg و پراکندگی بین مشاهدات چند منبع/چند venue انجام می‌شود؛ این داده‌ها فقط سلامت قیمت بازار را نشان می‌دهند و اثبات ذخایر، قابلیت بازخرید یا استقلال مالکیتی منابع نیستند.
- کنترل‌ها شامل هویت دارایی و ارز Peg، قیمت مثبت و متناهی، زمان مشاهده/دسترسی، تازگی، پوشش حداقل source و venue، تقدم زمان دسترسی policy بر همهٔ مشاهدات، و رد شناسهٔ شواهد خالی/تکراری است.
- اصلاح معنایی مهم: تعداد شناسه‌های منبع فقط به‌صورت `distinct_source_id_count` گزارش می‌شود؛ استقلال واقعی منبع ادعا نمی‌شود و صریحاً `source_independence=not_verified` باقی می‌ماند. یک source با چند venue، شرط حداقل source را پاس نمی‌کند.
- خروجی درس ۳۳ فقط context ریسک است: `stance=neutral`، `directional_vote=false`، `score=null`. انحراف Peg به‌تنهایی نباید LONG/SHORT تولید کند.
- تست‌های اختصاصی شامل depeg stress، آمار غیرمتناهی، شناسهٔ شواهد malformed/تکراری، تقدم زمان دسترسی policy، runner integration و عدم ادعای استقلال منبع است.
- CI روی commit `38809add09362c8f535d6d33f59b036d926764be`: Genesis Tests برابر **۶۲۰ passed / ۲۴ skipped**؛ Foundation Regression برابر **۴۵۷ passed / ۲ skipped**؛ ZIP Audit موفق. Replay تاریخی درس‌های ۳۱ و ۳۲ نیز موفق است.
- محدودیت باز: هنوز replay تاریخی اختصاصی چند venue برای USDC/USD یا stablecoin peg با آرشیو مستقل و checksum-verified اجرا نشده است؛ بنابراین درس ۳۳ از نظر پیاده‌سازی و regression نرم‌افزاری بررسی شده، اما نمرهٔ رسمی/اعتبار پیش‌بینی ندارد.
- وضعیت کلی Genesis بدون تغییر: `SHADOW_ONLY`، `genesis_score=null`، `verdict=UNKNOWN`، سفارش واقعی غیرفعال و بدون اثر بر Radar.



### نتیجهٔ replay تاریخی دو venue برای درس ۳۳ — ۲ دسامبر ۲۰۲۶

- آرشیو Binance Spot USDCUSDT aggregate trades و Bybit Spot USDCUSDT trades برای روز UTC برابر ۲۰۲۴-۰۳-۰۱ دریافت شد؛ آرشیو Binance با checksum ناشر تأیید شد و فایل Bybit با SHA256 ثابت‌شده در تست قفل شد.
- هر دو منبع ۲۴ بازهٔ ساعتی معتبر ساختند؛ مجموعاً **۴۸ مشاهده** وارد تابع واقعی درس ۳۳ شد.
- خروجی replay: median price برابر **0.9996 USDT**، انحراف از Peg برابر **4 bps** و پراکندگی بین دو venue برابر **9.0036 bps**؛ وضعیت در محدودهٔ policy بود.
- SHA256 Binance: `89c509d436a0bc237cf5bd672c839acbc789271688664bf90bcae83c150f0871`
- SHA256 Bybit: `aaaeb0312bac7bfc5e8a87ec04fcb68f7e960af2a6c92a2c64b6cd1191a77c65`
- CI روی commit `cb0975ba0952bfc4f230fb4b523a25351e0ce4ac`: replay تاریخی **۳۳ passed**؛ Genesis Tests **۶۲۰ passed / ۲۴ skipped**؛ ZIP Audit موفق. Foundation Regression روی همان کد اجرایی قبلی و بدون تغییر در فایل‌های engine: **۴۵۷ passed / ۲ skipped**.
- محدودیت: این replay یک روز تاریخی و فقط یک جفت USDCUSDT است؛ استقلال مالکیتی دو منبع cryptographically اثبات نشده و خروجی فقط اعتبار اجرای محاسبه را نشان می‌دهد، نه پیش‌بینی یا تضمین peg در آینده.
- **وضعیت درس ۳۳: پیاده‌سازی، تست‌های منفی/مرزی، اتصال Runner و replay تاریخی دو venue تکمیل فنی شد؛ نمرهٔ رسمی و تأیید پیش‌بینی ثبت نمی‌شود.**



## ممیزی تکمیلی درس ۳۴ — سلامت عملیاتی venue — ۲ دسامبر ۲۰۲۶

- ورودی heartbeat، زمان دسترسی، sequence gap و rejected-message برای هر venue بررسی می‌شود؛ venue تکراری، timestamp آینده، زمان دسترسی ناسازگار و شمارندهٔ منفی/نامعتبر رد می‌شوند.
- شناسهٔ evidence صریح خالی/نامعتبر و شناسهٔ تکراری بین venueها اکنون رد می‌شود؛ در حالت شناسهٔ غایب، شناسهٔ مشتق‌شده با venue و heartbeat ساخته و حالت هویت evidence گزارش می‌شود.
- اصلاح معنایی مهم: خرابی heartbeat یا sequence به‌تنهایی سیگنال نزولی بازار نیست. خروجی Lesson 34 اکنون `stance=neutral`، `risk_context_only=true` و `directional_vote=false` دارد؛ وضعیت degraded و نام venueهای مشکل‌دار جداگانه حفظ می‌شوند.
- Runner test تأیید می‌کند که حتی با venue degraded، نمره Genesis ساخته نمی‌شود و سفارش واقعی غیرفعال می‌ماند.
- CI روی commit `efedb18fcbe9697b426e0b029810325c9ccbaa72`: Genesis Tests برابر **۶۲۲ passed / ۲۴ skipped**؛ Foundation Regression برابر **۴۵۹ passed / ۲ skipped**؛ ZIP Audit موفق؛ replay تاریخی Lesson 33 برابر **۳۵ passed** و replayهای Lesson 31 و 32 موفق.
- **وضعیت Lesson 34:** اصلاحات کد، قرارداد evidence، تست‌های منفی و Runner integration انجام شد؛ replay تاریخی اختصاصی چند venue برای operational heartbeat هنوز اجرا نشده و نمرهٔ رسمی ندارد.
- سیاست کلی حفظ است: `SHADOW_ONLY`، `genesis_score=null`، `verdict=UNKNOWN`، بدون سفارش واقعی و بدون اثر جانبی روی Radar.



### تکمیل ممیزی مرزی Lesson 34 — ۲ دسامبر ۲۰۲۶

- مشخص شد صفر برای حد آستانهٔ عملیاتی یک مقدار معتبر و معنادار است (مثلاً تحمل صفر sequence gap یا صفر پیام ردشده). parser اختصاصی `_nonnegative_int` اضافه شد تا آستانهٔ صفر پذیرفته شود، در حالی که مقدار منفی، bool و مقدار غیرصحیح رد می‌شود.
- تست مرزی با هر سه حد برابر صفر اجرا شد؛ venueهای سالم با heartbeat دقیقاً در زمان مشاهده، بدون gap و بدون پیام ردشده، وضعیت healthy گرفتند.
- CI نهایی روی commit `f099e33d9ea1cbb223d6757e63e900004b872848`: Genesis Tests برابر **۶۲۳ passed / ۲۴ skipped**؛ Foundation Regression برابر **۴۶۰ passed / ۲ skipped**؛ ZIP Audit موفق؛ replay تاریخی Lesson 33 برابر **۳۶ passed**؛ replayهای Lesson 31 و 32 نیز موفق.
- این اصلاحات فقط parser آستانه و تست‌ها را گسترش دادند؛ سیاست `SHADOW_ONLY`، عدم رأی جهت‌دار Lesson 34، score=null و غیرفعال‌بودن سفارش واقعی حفظ شده است.


## تکمیل ممیزی درس ۳۵ و آغاز درس ۳۶ — ۲ دسامبر ۲۰۲۶

### درس ۳۵ — هماهنگ‌کننده اجماع متوازن حوزه‌ها
- ممیزی تکمیلی ورودی‌های ۱ تا ۳۴ انجام شد: status wrapper/result، زمان مشاهده و دسترسی، شناسه‌های source/evidence/event، تکرار شناسه درون هر container، overlap بین درس‌ها، دروازهٔ درس ۲۵ و ممیزی درس ۳۰ کنترل می‌شوند.
- یک ایراد واقعی اصلاح شد: شناسهٔ evidence/event خالی یا malformed و شناسهٔ تکراری داخل همان فهرست قبلاً می‌توانست بی‌صدا نادیده گرفته شود؛ اکنون درس مربوطه invalid و coordinator غیرآماده می‌شود. ترتیب زمانی نیز به observed <= available <= audit time محدود شد.
- CI روی commit `d74caa7fd245d1b025161f0eb666384fdaefc10a`: Genesis Tests **624 passed / 24 skipped**؛ Foundation Regression **461 passed / 2 skipped**؛ ZIP Audit موفق؛ replay درس‌های ۳۱، ۳۲ و ۳۳ موفق.
- وضعیت درس ۳۵: پیاده‌سازی، تست‌های منفی/مرزی و ممیزی فنی تکمیل شد. vote_ready فقط وقتی true می‌شود که upstreamها، درس ۲۵ و درس ۳۰ واقعاً آماده باشند؛ این وضعیت به معنی تأیید پیش‌بینی یا مجوز معامله نیست.

### درس ۳۶ — فشار هزینهٔ Funding در قراردادهای Perpetual
- آغاز سخت‌سازی هویت evidence: شناسهٔ صریح خالی/malformed و شناسهٔ تکراری دیگر با شناسهٔ مشتق‌شده پوشانده نمی‌شود؛ هر دو حالت رد می‌شوند.
- برای evidence IDهای مشتق‌شده، تعداد و حالت هویت جداگانه گزارش می‌شوند. استقلال مالکیتی sourceها ادعا نمی‌شود و `source_independence=not_verified` است.
- Funding برای LONG/SHORT به‌صورت هزینهٔ حمل سمت‌دار تفسیر می‌شود؛ فشار هزینهٔ funding فقط evidence متناقض با کاندید است، نه پیش‌بینی مستقل قیمت. خروجی score و forecast ندارد.
- این مرحله هنوز منتظر CI نهایی تغییرات جدید است؛ replay تاریخی چندمنبعی Funding هنوز انجام نشده و نمرهٔ رسمی درس ۳۶ ثبت نمی‌شود.
- سیاست `SHADOW_ONLY`، `genesis_score=null`، `verdict=UNKNOWN`، عدم اثر بر Radar و غیرفعال بودن سفارش واقعی حفظ می‌شود.

### نتیجهٔ تست یکپارچهٔ آغاز درس ۳۶ — ۲ دسامبر ۲۰۲۶
- تست Runner واقعی درس ۳۶ اضافه شد: Funding دو venue به `run_lessons_36_to_40` داده می‌شود و بررسی می‌شود که درس ۳۶ خروجی available و context متناقض با LONG تولید کند، اما score، verdict معاملاتی یا سفارش فعال نشود.
- CI روی commit `ae987a1038cd67aeb6b3afa3c7f875615bfdfd09`: Genesis Tests **627 passed / 24 skipped**؛ ZIP Audit موفق.
- این نتیجه تست نرم‌افزاری و اتصال در runner همین بسته را تأیید می‌کند؛ هنوز replay تاریخی Funding با آرشیو چندمنبعی و ارزیابی خارج از نمونه انجام نشده است. نمرهٔ رسمی و ادعای پیش‌بینی برای درس ۳۶ ثبت نمی‌شود.


## ادامهٔ درس ۳۷ و شروع درس ۳۸ — ۲ دسامبر ۲۰۲۶

### درس ۳۷ — سخت‌سازی سطح اختیار
- اشکال جفت‌سازی بین sourceها اصلاح شد: Call و Put فقط از یک source و یک expiry جفت می‌شوند؛ برای هر tenor حداقل تعداد sourceهای معتبر اعمال می‌شود.
- شناسهٔ contract اجباری شد تا چند strike در یک chain پشتیبانی شود و نزدیک‌ترین قرارداد به |delta|=0.25 انتخاب شود. قرارداد تکراری در یک source رد می‌شود.
- واحد IV صریحاً percent شد؛ decimal یا واحد نامشخص رد می‌شود و سقف قابل‌تنظیم `max_implied_vol_pct` با پیش‌فرض ۱۰۰۰ درصد اضافه شد.
- منبع بالقوهٔ replay تاریخی مشخص شد: Tardis options_chain برای Deribit و OKX فیلدهای timestamp، expiry، IVهای bid/ask/mark و delta را مستند کرده و برای روز اول ماه نمونهٔ CSV بدون API key دارد. با این حال فایل خام در محیط دریافت و checksum نشده و replay واقعی اجرا نشده است.
- Lesson 37 همچنان risk-only است: `stance=neutral`، `directional_vote=false`، بدون Genesis score و بدون رأی در Lesson 40.

### درس ۳۸ — تاب‌آوری عمق پس از شوک
- Freshness اکنون بر اساس قدیمی‌ترین زمان بازیابی سنجیده می‌شود؛ وجود یک شوک تازه دیگر نمونه‌های قدیمی را پنهان نمی‌کند.
- evidence ID صریح خالی/malformed و تکراری رد می‌شود؛ ID مشتق‌شده و حالت identity گزارش می‌شوند.
- ایراد معنایی رأی نیز اصلاح شد: `poor_resilience` فقط context ریسک اجرا است؛ خروجی `stance=neutral`، `risk_context_only=true` و `directional_vote=false` دارد و Lesson 38 از domain voteهای Lesson 40 حذف شده است.
- تست Runner برای اطمینان از دسترسی Lesson 38 از مسیر `run_lessons_36_to_40` اضافه شد. CI روی commit `d006972269088df383948255c62ce2cc6615853e` موفق شد: **639 passed, 24 skipped**؛ ZIP Audit نیز موفق.
- بازپخش تاریخی معتبر نیازمند L2/book snapshot با تعریف ثابت عمق و پنجرهٔ شوک از پیش تعیین‌شده است؛ هنوز فایل خام و checksum موجود نیست.

### سیاست مشترک
- هیچ درس جدید یا قابلیت معاملاتی اضافه نشده؛ اصلاحات فقط برای صحت محاسبه، provenance و جلوگیری از رأی جهت‌دار اشتباه بوده‌اند.
- حالت `SHADOW_ONLY`، `genesis_score=null`، `verdict=UNKNOWN`، بدون side-effect در Radar و سفارش واقعی غیرفعال حفظ شده است.


## ممیزی عمیق‌تر Lesson 38 — ۲ دسامبر ۲۰۲۶

- یک اشکال آماری مهم کشف شد: ردیف‌های چند منبع برای یک شوک canonical قبلاً می‌توانستند به‌عنوان چند shock مستقل شمرده شوند. اکنون داده‌ها ابتدا در سطح `event_id` تجمیع می‌شوند؛ `shock_count` فقط رویدادهای یکتا را می‌شمارد و `observation_count` تعداد ردیف‌های منبع را جدا نشان می‌دهد.
- `depth_metric_id` به ورودی و policy افزوده شد؛ baseline و post-shock باید از metric یکسان مانند quote-notional در 50 bps استفاده کنند. snapshot پایه نیز با `pre_shock_snapshot_time_ms` مشخص و در freshness لحاظ می‌شود.
- اشکال معنایی مهم‌تری نیز برطرف شد: از یک snapshot پس از شوک نمی‌توان «زمان واقعی بازیابی کامل» را نتیجه گرفت. API اکنون `post_shock_snapshot_time_ms` و افق ثابت `target_post_shock_delay_ms` را می‌گیرد و به‌جای `median_recovery_time_ms`، `median_post_shock_observation_delay_ms` گزارش می‌کند. فقط نسبت عمق در افق ثابت برای poor-resilience استفاده می‌شود.
- دانلود آرشیو Tardis از runtime این نشست به علت DNS resolve نشدن دامنه انجام نشد؛ هیچ فایل یا checksum و replay تاریخی ثبت نشده است. منطق روش L2 و قاعدهٔ as-of در مستند Lesson 38 ثبت شده‌اند.
- CI روی commit `e4cc79d83a1d88c5a2a28bb8b40bbd18ea3f76c9` موفق شد: **643 passed, 24 skipped**؛ ZIP Audit نیز موفق. این تست‌ها صحت نرم‌افزاری تغییرات را تأیید می‌کنند، نه کیفیت بازار یا پیش‌بینی‌پذیری.


## آداپتور بازپخش آفلاین Lesson 38 — ۲ دسامبر ۲۰۲۶

- آداپتور آفلاین Tardis `book_snapshot_25` به `backend/learning/tardis_book_snapshot_replay.py` افزوده شد؛ فقط CSV/CSV.GZ محلی می‌خواند و هیچ شبکه یا داده زنده‌ای استفاده نمی‌کند.
- metric ثابت top-25 با باند 50bps، baseline صرفاً گذشته‌نگر، افق ثابت پس از شوک، زمان در دسترس بودن داده و SHA-256 آرشیو در خروجی لحاظ شده‌اند.
- تست‌ها در `tests/test_tardis_book_snapshot_replay.py` هستند و فقط fixture مصنوعی را پوشش می‌دهند؛ این تست‌ها replay واقعی بازار نیستند.
- راهنمای فارسی: `docs/storm_genesis/LESSON_38_TARDIS_OFFLINE_REPLAY_FA.md`.
- آرشیو واقعی هنوز دریافت نشده؛ بنابراین replay تاریخی، نمره رسمی و verdict معتبر نداریم. `score=null` و `verdict=UNKNOWN` حفظ می‌شوند.


- آزمون CI آداپتور Lesson 38 روی commit کد `dd25b1ba2abfbf8b0754ca7635493dd1aa3aed50` موفق شد: **655 passed, 24 skipped** (run `46877119403`). این تأیید نرم‌افزاری است، نه replay تاریخی واقعی.


- توسعهٔ بعدی Lesson 38: CLI اکنون parser → استخراج رویداد → اجرای `analyze_liquidity_resilience` → گزارش Shadow-only را یکپارچه اجرا می‌کند. baseline evidence تمام snapshotهای دخیل را با SHA-256 ترکیبی ثبت می‌کند. CI نهایی: **658 passed, 24 skipped**، run `46896890936` موفق.
- این تأیید نرم‌افزاری است؛ آرشیو واقعی هنوز موجود نیست و replay تاریخی/نمرهٔ رسمی همچنان pending است.


## درس ۳۸ — اصلاح نسخهٔ v2 ترتیب زمانی Tardis
- اشکال ممیزی: الزام صعودی بودن timestamp صرافی در کل CSV با قرارداد رسمی Tardis سازگار نبود؛ ترتیب فایل، ترتیب capture است و timestampهای exchange می‌توانند regression داشته باشند.
- اصلاح: adapter ترتیب capture را حفظ می‌کند، baseline را فقط از ردیف‌های قبلیِ در دسترس و دارای زمان صرافی قبل از شوک می‌سازد و post-shock را فقط از ردیف‌های بعدی capture انتخاب می‌کند.
- تست‌های regression برای exchange timestamp غیر monotonic و ترتیب capture خراب اضافه شدند.
- نسخهٔ adapter به v2 تغییر کرد؛ مستند Lesson 38 نیز اصلاح شد.
- این تغییرات هنوز CI نهایی نشده‌اند. replay واقعی Tardis و ارزیابی خارج از نمونه همچنان در انتظار آرشیو واقعی است؛ نمره رسمی درس ۳۸ صادر نمی‌شود.


## گسترش منابع ورودی Genesis — ۲ دسامبر ۲۰۲۶

- کاتالوگ ماشینی منابع تاریخی برای تمام درس‌های ۱ تا ۶۴ در `backend/learning/storm_genesis_source_catalog.py` ایجاد شد؛ ترتیب providerهای جایگزین به تفکیک درس مشخص است.
- منابع ثبت‌شده: Binance Vision، Bybit historical archives، Tardis CSV، CryptoStruct archives، CoinGecko، CoinPaprika، Coin Metrics Community، DefiLlama، FRED/ALFRED، GDELT و آرشیوهای دستی timestamped برای news/social/tokenomics/universe/transfers/calendar/portfolio.
- تفاوت مهم: تعداد providerهای ثبت‌شده به معنی استقلال اثبات‌شده یا دریافت‌شدن آرشیو نیست. هر archive باید manifest، SHA-256، schema، timezone، coverage، source identity و available_at معتبر داشته باشد.
- درس‌های ۳۷ (options chain) و ۲۹ (portfolio weights) عمداً به منبع اختصاصی محدود مانده‌اند؛ دادهٔ نامرتبط برای پر کردن آن‌ها استفاده نمی‌شود. درس‌های هماهنگ‌کننده نیز provider مستقل بازار نمی‌گیرند.
- درس‌های ۵۶ تا ۶۴ فقط آرشیو آفلاین publisher/RSS را برای ممیزی مقاله می‌پذیرند؛ GDELT صرفاً زمینهٔ رویداد است و جایگزین publication/first-seen metadata مقاله نیست.
- تابع `build_historical_source_plan` فقط plan می‌سازد و هیچ شبکه‌ای را فراخوانی نمی‌کند. `validate_archive_manifest` manifest فایل محلی را بررسی می‌کند.
- تست‌های جدید `tests/test_storm_genesis_source_catalog.py` پوشش ۶۴ درس، fallbackها، مسیرهای داخلی، manifest و guard تاریخی را بررسی می‌کنند. CI نهایی این commit هنوز باید تأیید شود.
- این مرحله downloader یا ingestion واقعی جدیدی را متصل نکرده است؛ گام بعد adapter آفلاین و replay واقعی برای هر خانوادهٔ داده است.
- سیاست ثابت: `HISTORICAL_DATA_ONLY / LIVE_GATEWAY_DEFERRED / SHADOW_ONLY`، بدون امتیاز و verdict تأییدنشده.

- تکمیل تکمیلی: `resolve_historical_archive_fallback` اولین آرشیو معتبر را با ترتیب اولویت هر درس انتخاب می‌کند؛ coverage و زمان دسترسی در cutoff تصمیم را کنترل می‌کند و در صورت شکست provider بعدی را بررسی می‌کند. دامنه‌های کمکی capital-flow درس ۱۳ و news-event-context درس ۵۲ نیز از دادهٔ اصلی جدا شده‌اند.

- اصلاح زمانی مهم در fallback: زمان دانلود/دریافت فایل آرشیو با زمان قابل‌دانستن دادهٔ داخل آن یکی نیست. manifest اکنون `record_availability_model` می‌خواهد؛ resolver آرشیو را بر اساس پوشش انتخاب می‌کند و صریحاً `point_in_time_filter_required=true` می‌دهد تا adapter هر ردیف را با زمان دسترس‌پذیری خودش نسبت به cutoff تصمیم فیلتر کند. آرشیو دریافت‌شده در زمان بعدی به‌تنهایی مجوز استفاده از اطلاعات آینده نیست.

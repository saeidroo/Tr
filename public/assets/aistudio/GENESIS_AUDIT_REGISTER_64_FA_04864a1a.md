# دفتر ممیزی اجرایی Storm Genesis — دفتر جاری ۶۴ درس

**مبنای سورس:** مخزن saeidroo/Sang، شاخهٔ main، runner مرکزی و ماژول‌های Lessons 1–64؛ آخرین مبنای CI سبز در این دفتر commit `5e0fe73e3a05c158c1495203cc37478e0770d16a` است. تاریخ به‌روزرسانی: ۳۰ نوامبر ۲۰۲۶.

**وضعیت کلی:** کد و توابع Lessons 1–64 در سورس هستند و runner مرکزی آن‌ها را به‌صورت ترتیبی فراخوانی می‌کند؛ اما اجرای توابع با ورودی خالی یا fixture، اتصال زنده را ثابت نمی‌کند. موتور کامل هنوز در مسیر واقعی نصب‌شدنی V23.0.334 ادغام و به feedهای لازم وصل نشده؛ مسیر `/api/news/impact` نیز runner کامل را اجرا نمی‌کند. آخرین CI روی commit `5e0fe73e3a05c158c1495203cc37478e0770d16a` برابر **۳۸۲ تست موفق** است؛ این‌ها unit/regression و fixture هستند، نه تست معاملهٔ زنده. وضعیت معامله همچنان **BLOCKED / SHADOW_ONLY / UNKNOWN** است.
## قانون قطعی دریافت داده — تاریخی تا پایان پروژه

تمام بررسی‌ها و تست‌های Genesis از این پس فقط با دادهٔ تاریخی و آرشیوشده انجام می‌شوند؛ از جمله داده‌های رسمی تاریخی صرافی‌ها، آرشیو خبر/رویداد، داده‌های on-chain تاریخی، snapshotهای تاریخی معتبر و fixtureهای مصنوعیِ صریحاً برچسب‌خورده. در دورهٔ توسعه هیچ API زنده، WebSocket، stream یا polling به Genesis وصل یا اجرا نمی‌شود. ساخت و اتصال درگاه live نیز تا بعد از تکمیل پروژه و ورود به مرحلهٔ فعال‌سازی برنامه ممنوع/موکول است. اگر دادهٔ تاریخی معتبر وجود نداشت، محدودیت ثبت و ورودی unavailable می‌ماند؛ دادهٔ زنده یا مقدار ساختگی جایگزین نمی‌شود. مرجع قطعی: `docs/storm_genesis/DATA_SOURCE_POLICY_FA.md`.

این سیاست بر هر اشارهٔ قدیمی به «اتصال بعدی فید» یا «تست زنده» در دفتر حاضر اولویت دارد: درگاه live فقط پس از تکمیل پروژه بررسی می‌شود.

## اصلاح اختلاف نسخهٔ قبلی

ارزیابی «درس ۱ نیمه‌کاره» که در مرحلهٔ قبلی مطرح شد، فقط دربارهٔ بستهٔ قدیمی `Curriculum_CodeBuild.zip` بود. در سورس فعلی `main`، درس ۱ با `analyze_market_structure` در فایل `storm_genesis_market_structure.py` پیاده‌سازی شده و فایل اختصاصی آن اکنون ۳۰ تابع تست دارد. مبنای ممیزی حاضر سورس جدید `main` است؛ بستهٔ قدیمی نباید به‌عنوان نسخهٔ معتبر نهایی استفاده شود.

## وضعیت تست

- GitHub Actions، workflow با ۱۴ فایل تست، run `46296321396` روی commit `30ef995`: **۳۵۳ تست pytest موفق** در ۰٫۸۸ ثانیه با Python 3.11.18. ZIP Audit run `46296321411` نیز موفق است.
- در ۱۴ فایل تست، **۳۴۱ تابع تست صریح** با نام `test_...` قابل شمارش است؛ تفاوت تا ۳۵۲ به caseهای پارامتری‌شده مربوط است.
- این CI اجرای unit/regression با fixture را اثبات می‌کند؛ دادهٔ زندهٔ اینترنت/صرافی، نصب V23، اجرای Flask/API، UI و مسیر Radar تا Genesis را اثبات نمی‌کند. تست‌های regression تضمین می‌کنند که نبود `available_at_ms` در خروجی upstream درس ۳۱ با زمان runner پر نشود و درس ۴۰ رأی را ABSTAIN کند؛ همچنین قیمت تکراری در یک order book تک‌صرافی دیگر جمع زده نمی‌شود و snapshot به invalid_levels می‌رود.
- ZIP برنامهٔ V23.0.334 به‌صورت محلی ۴۳ تست مرتبط با stream و news bridge را پاس کرده است؛ این تست‌ها نیز fixture/mocked هستند و route کامل Genesis را اجرا نمی‌کنند.

## ثبت درس‌به‌درس

| درس | موضوع | کد/تابع فعلی | نقش در رأی | منبع برنامه و محدودیت کلیدی |
|---:|---|---|---|---|
| 1 | هویت ابزار و ریزساختار بازار | `storm_genesis_market_structure.py · analyze_market_structure` | شواهد بازار؛ به‌تنهایی رأی مستقل معامله نیست | استریم Binance/Bybit در V23 موجود؛ adapter به runner وصل نیست؛ سطح قیمت تکراری در یک snapshot واحد رد می‌شود تا عمق بادشده گزارش نشود؛ تطبیق دستهٔ Spot/Derivatives، contract multiplier و هویت trade batch باید دقیق بماند. ۲۸ تست مستقل برای Lesson 1. |
| 2 | هندسهٔ کندل و زمان بسته‌شدن | `storm_genesis_foundation.py · normalize_ohlcv → analyze_candles` | ویژگی/شواهد قیمت؛ نه رأی مستقل | کنترل OHLCV، مرز close inclusive/exclusive، کندل بسته، ترتیب و gap در sidecar پیاده‌سازی و تست شده؛ اتصال live provider به V23 runner هنوز تأیید نشده است. explicit-null close-time دیگر از interval جعل نمی‌شود. |
| 3 | بازده و ریسک تاریخی | `storm_genesis_foundation.py · analyze_return_risk` | شواهد ریسک؛ نه پیش‌بینی سود | همان تاریخچهٔ OHLCV برنامه؛ هزینهٔ معامله، Funding و لغزش باید در ارزیابی پیامد تاریخی جداگانه لحاظ شوند. |
| 4 | کیفیت حجم و نقدشوندگی مشاهده‌شده | `storm_genesis_foundation.py · analyze_volume_quality` | شواهد حجم/نقدشوندگی | OHLCV و snapshot نقدشوندگی در صورت ارائه؛ نبود provenance و timestamp معتبر باید partial بماند؛ حجم کندل جای دفتر سفارش را نمی‌گیرد. |
| 5 | سوئینگ‌های تأییدشده و ساختار روند | `storm_genesis_foundation.py · detect_swings` | شواهد ساختار قیمت | کندل تاریخی چندتایم‌فریم؛ pivot فقط پس از بسته‌شدن right bars؛ BOS/CHoCH چندتایم‌فریم در درس ۲۱ است. |
| 6 | رژیم نوسان | `storm_genesis_context.py · analyze_volatility_regime` | زمینهٔ نوسان؛ غیرجهت‌دار | کندل‌های تاریخی/زنده پس از adapter؛ ATR و RV توصیفی‌اند؛ پیش‌بینی آینده نیستند. |
| 7 | نواحی حمایت و مقاومت | `storm_genesis_context.py · build_support_resistance_zones` | زمینهٔ ساختار قیمت | کندل‌های بسته‌شده؛ pivot تأییدنشده/آینده نباید وارد ناحیه شود. |
| 8 | جریان سفارش و دفتر سفارش | `storm_genesis_context.py · analyze_order_flow` | شواهد جریان سفارش؛ stance جهت‌دار مستقل در همهٔ حالت‌ها ندارد | Binance/Bybit book + trades موجود در V23؛ OFI کامل/cancellation flow هنوز پیاده نیست؛ payload stream به runner وصل نیست. |
| 9 | زمینهٔ مشتقات | `storm_genesis_context.py · analyze_derivatives_context` | زمینهٔ Funding/OI/Liquidation؛ رأی خودکار جهت‌دار نیست | Funding history چندصرافی و Bybit flow endpoints در V23؛ واحد OI، دستهٔ ابزار و هویت منبع باید یکسان؛ داده به Genesis تحویل نمی‌شود. |
| 10 | پهنای بازار | `storm_genesis_context.py · analyze_market_breadth` | زمینهٔ بازار/گروه | Binance exchangeInfo نمادهای فعال، اما snapshot تاریخی universe تأیید نشده؛ BTC dominance فقط با همهٔ market capها و universe کامل/هم‌زمان معتبر است. |
| 11 | همبستگی بازار و ارتباط بین دارایی‌ها | `storm_genesis_advanced.py · analyze_market_correlation` | زمینهٔ هم‌حرکتی، بدون رأی مستقل الزامی | سری قیمت چنددارایی در history؛ Pearson و beta؛ Spearman/residual correlation هنوز نیست؛ snapshot باید هم‌زمان باشد. |
| 12 | رژیم بازار و هم‌زمانی روندها | `storm_genesis_advanced.py · synthesize_market_regime` | تجمیع داخلی؛ غیررأی‌دهنده | خروجی درس‌های ۵،۶،۱۰،۱۱؛ HMM و regime persistence پیاده نشده؛ رأی دوم نمی‌سازد. |
| 13 | فشار نقدشوندگی و جریان سرمایه | `storm_genesis_advanced.py · analyze_liquidity_stress_and_capital_flow` | ریسک/زمینه؛ جریان سرمایه اثبات خرید/فروش نیست | Orderbook/trade/transfer inputs؛ انتقال On-chain live در برنامه اثبات نشده؛ VWAP/slippage و اصالت برچسب جریان on-chain محدود است. |
| 14 | اهرم، لیکوییدیشن و آبشار کاهش اجباری موقعیت‌ها | `storm_genesis_advanced.py · analyze_leverage_liquidation_cascade` | ریسک آبشاری؛ hypothesis rule-based | Bybit derivatives data برخی زمینه‌ها؛ feed کامل liquidation اثبات نشده؛ علت‌ومعلول یا trigger رسمی venue را اثبات نمی‌کند؛ به Mark Price و feed معتبر نیاز دارد. |
| 15 | سلامت داده، نرمال‌سازی OHLCV و بازنمونه‌گیری امن | `storm_genesis_advanced.py · analyze_data_integrity + foundation normalizer` | دروازهٔ کیفیت؛ رأی جهت قیمت نیست | تاریخچهٔ کندل و داده‌های provider؛ دروازه باید برای کل زنجیره pass باشد؛ metadata self-reported، اصالت رمزنگاری‌شده نیست. |
| 16 | اخبار و ریسک رویدادهای کلان | `storm_genesis_extended.py · analyze_news_event_risk` | ریسک رویداد؛ source/time dependent | CoinDesk, Cointelegraph, Forex Factory در V23؛ طبقه‌بندی حقیقت/جهت خبر به‌طور خودکار انجام نمی‌شود؛ payload این درس به runner یکپارچه نیست. |
| 17 | احساسات جمعی و کیفیت منبع | `storm_genesis_extended.py · analyze_crowd_sentiment` | زمینهٔ sentiment؛ نه رأی Long/Short خودکار | منبع اجتماعی معتبر و live برای V23 تأیید نشده؛ bot/concentration/source groups وابسته به provider و metadata واقعی است. |
| 18 | عرضه، unlock و emission توکن | `storm_genesis_extended.py · analyze_token_supply_schedule` | ریسک عرضه؛ نه اثبات فروش | تقویم unlock/supply چندمنبعی در V23 تأیید نشده؛ اعلام unlock به‌تنهایی فروش واقعی را ثابت نمی‌کند. |
| 19 | هزینهٔ اجرای فرضی و اثر دفتر سفارش | `storm_genesis_extended.py · estimate_execution_cost` | امکان‌پذیری اجرا/ریسک هزینه؛ نه جهت بازار | snapshot دفتر سفارش در V23 موجود؛ fee tier، اندازه سفارش، عمق و لغزش باید از venue و حساب واقعی تغذیه شود؛ سفارش ارسال نمی‌شود. |
| 20 | نقطهٔ کنترل هماهنگی ۱ تا ۱۹ | `storm_genesis_consensus.py · checkpoint داخل run_full_genesis_evidence` | checkpoint؛ independent_vote=False | خروجی داخلی runner؛ نباید به‌عنوان رأی بیستم شمرده شود. |
| 21 | ساختار چندتایم‌فریمی، BOS/CHoCH | `storm_genesis_research.py · analyze_multi_timeframe_structure` | شواهد ساختار/جهت در چند بازه | کندل‌های چندتایم‌فریم در history؛ همهٔ کندل‌ها باید بسته، هم‌فاصله و دارای زمان تأیید باشند. |
| 22 | یکپارچگی قیمت بین صرافی‌ها | `storm_genesis_research.py · analyze_cross_venue_integrity` | کیفیت/ریسک venue؛ نه لزوماً جهت | V23 Binance/Bybit Spot confirmation؛ دامنه محدود؛ دو venue مستقل، instrument/quote مشابه و skew/freshness لازم؛ Genesis اتصال ندارد. |
| 23 | فعالیت شبکه و دادهٔ On-chain | `storm_genesis_research.py · analyze_onchain_network_activity` | زمینهٔ شبکه؛ غیرمعادل جریان صرافی | Provider معتبر On-chain در V23 تأیید نشده؛ شناسهٔ observation، chain، unit، period و زمان قابل ممیزی لازم است. |
| 24 | اعتبارسنجی پیامد تاریخی و Walk-forward | `storm_genesis_research.py · evaluate_walk_forward_outcomes` | دروازهٔ اعتبارسنجی؛ نه رأی جهت بازار | OHLCV/نتایج تاریخی و هزینهٔ معامله؛ تابع labels/split/purge/embargo را می‌سنجد؛ مدل fit یا score را کالیبره نمی‌کند. |
| 25 | هماهنگ‌کنندهٔ نهایی ۱ تا ۲۴ و ۲۶ تا ۲۹ | `storm_genesis_consensus.py · aggregate_genesis_evidence` | هماهنگ‌کننده؛ رأی مستقل ندارد | خروجی واقعی تمام زیرموتورها + previous-day candle data؛ L15/L24/L26 gates، provenance، timestamp، overlap و conflict باید پاس شوند. |
| 26 | یادگیری الگوهای کندل روز قبل | `storm_genesis_market_dynamics.py · evaluate_previous_day_candle_learning` | دروازه/زمینهٔ آموزشی؛ نه رأی مستقل بازار | آموزش الگو + کندل روزانهٔ بسته‌شده از دیتای برنامه؛ هر دو ورودی training و daily observations الزامی؛ اتصال واقعی مدل/رکوردهای app به runner تأیید نشده. |
| 27 | خوشه‌بندی و ماندگاری نوسان | `storm_genesis_market_dynamics.py · analyze_volatility_clustering` | زمینهٔ نوسان؛ غیرجهت‌دار | بازده کندل‌های تاریخی؛ خودهمبستگی قدرمطلق بازده؛ forecast نیست. |
| 28 | قدرت نسبی مقطعی نامزد در گروه همتا | `storm_genesis_market_dynamics.py · analyze_cross_sectional_strength` | شاهد supports/contradicts وابسته به cohort | قیمت چنددارایی + universe تاریخی؛ snapshot مشترک و کنترل survivorship لازم؛ تاریخچهٔ top-100 فعلاً وجود ندارد. |
| 29 | ریسک تمرکز مواجهه و bucketها | `storm_genesis_market_dynamics.py · analyze_candidate_exposure_risk` | ریسک سبد/Exposure؛ معمولاً gate/زمینه | موقعیت‌ها/سبد؛ اتصال دادهٔ پرتفوی به Genesis اثبات نشده؛ منع دوباره‌شماری و exposure bucket/HHI؛ سفارش اجرا نمی‌کند. |
| 30 | ممیزی یکپارچگی درس‌های ۱ تا ۲۹ | `storm_genesis_market_dynamics.py · coordinate_lessons_1_to_29` | ممیز غیررأی‌دهنده | خروجی L1–29؛ گزارش audit؛ جایگزین کیفیت واقعی upstream نیست. |
| 31 | ارزش حراج و VWAP حجمی | `storm_genesis_lessons_31_35.py · analyze_auction_value` | side-aware evidence بر پایه candidate_side | کندل/معاملات/حجم بازار؛ منبع trade-level به runner وصل نیست؛ VWAP باید از معاملات هم‌منبع و هم‌پنجره باشد؛ candle-derived ≠ exact trade VWAP. |
| 32 | ریسک دنبالهٔ نزولی VaR/ES | `storm_genesis_lessons_31_35.py · analyze_downside_tail_risk` | ریسک نزولی/مانع؛ نه رأی فروش | تاریخچهٔ بازده؛ تاریخی است، forecast نیست؛ هزینه/اهرم وابسته به ورودی. |
| 33 | سلامت peg استیبل‌کوین | `storm_genesis_lessons_31_35.py · analyze_stablecoin_peg_integrity` | ریسک peg/quality؛ not bullish/bearish | قیمت stablecoin چند venue؛ قیمت بازار ≠ اثبات ذخایر؛ feed مستقل/venue diversity لازم. |
| 34 | سلامت عملیاتی venue | `storm_genesis_lessons_31_35.py · analyze_venue_operational_health` | ریسک اجرا/کیفیت venue | heartbeat/sequence از streamهای app بالقوه؛ باید raw stream telemetry به runner داده شود؛ API integration موجود نیست. |
| 35 | اجماع متوازن دامنه‌های شواهد ۱ تا ۳۴ | `storm_genesis_lessons_31_35.py · coordinate_lessons_1_to_34` | تجمیع رأی evidence؛ رأی مستقل جدید نیست | خروجی upstream 1–34؛ حداقل ۳ دامنه، پوشش، L15/L24/L26 gates، نبود conflict/overlap؛ approval معامله نیست. |
| 36 | فشار Funding قراردادهای دائمی | `storm_genesis_lessons_36_40.py · analyze_funding_pressure` | side-aware هزینهٔ carry؛ نه رأی جهت خام | Funding V23 از ۶ venue پشتیبانی می‌شود؛ interval، mark/settlement time، instrument و سمت نامزد باید match شوند؛ هیچ adapter خودکار ندارد. |
| 37 | سطح نوسان ضمنی اختیار معامله | `storm_genesis_lessons_36_40.py · analyze_options_volatility_surface` | زمینهٔ options؛ غیرجهت‌دار | Options provider/IV surface در برنامه تأیید نشده؛ call/put delta و maturities هم‌زمان و قابل‌اعتماد نیاز دارد. |
| 38 | تاب‌آوری نقدشوندگی و بازیابی عمق | `storm_genesis_lessons_36_40.py · analyze_liquidity_resilience` | ریسک/زمینه؛ نیازمند شوک یکتا | دفتر سفارش ذخیره‌شده، اما shock/recovery feed pipeline تأیید نشده؛ قبل/بعد شوک و event_id یکتا الزامی. |
| 39 | Basis نقدی/دائمی | `storm_genesis_lessons_36_40.py · analyze_spot_perpetual_basis` | زمینهٔ basis؛ به‌تنهایی رأی جهت نیست | Spot/perpetual قیمت‌های هم‌زمان؛ instrument، venue و زمان مستقل باید align شوند. |
| 40 | هماهنگ‌کنندهٔ نهایی ۱ تا ۳۹ | `storm_genesis_lessons_36_40.py · coordinate_lessons_1_to_39` | تجمیع دامنه‌ها؛ رأی مستقل ندارد | L1–39 واقعی؛ پوشش و provenance کامل + L35 ready؛ SUPPORTS evidence ≠ long. |
| 41 | فشار لیکوییدیشن اجباری | `storm_genesis_lessons_41_45.py · analyze_liquidation_pressure` | شاهد side-aware؛ adverse pressure می‌تواند contradict کند | Liquidation feed exchange برای app end-to-end تأیید نشده؛ event ID، venue، side، timestamp و notional باید دقیق باشند. |
| 42 | رژیم تغییر Open Interest | `storm_genesis_lessons_41_45.py · analyze_open_interest_regime` | زمینه؛ neutral/non-directional | Bybit flow endpoint OI exists; data contract to Genesis missing؛ OI rising/falling به‌تنهایی Long/Short یا جهت قیمت نیست. |
| 43 | فشار عدم‌تعادل دفتر سفارش | `storm_genesis_lessons_41_45.py · analyze_order_book_pressure` | side-aware pressure | V23 Binance/Bybit order books؛ snapshotهای مستقل و زمان‌دار؛ باید sequence integrity، instrument key و واحد عمق یکسان وارد شود. Bybit standard book، RPI را نشان نمی‌دهد و RPI stream جداست؛ نبود RPI باید در پوشش عمق ثبت شود. |
| 44 | جریان معاملات تهاجمی | `storm_genesis_lessons_41_45.py · analyze_aggressor_flow` | side-aware taker flow | V23 Binance aggTrade و Bybit publicTrade streams؛ trade IDs یکتا، taker side، source identity و age؛ stream to Genesis not wired. |
| 45 | ممیزی نهایی ۱ تا ۴۴ | `storm_genesis_lessons_41_45.py · coordinate_lessons_1_to_44` | ممیز non-voting | نتایج L1–44 + L40؛ همهٔ source/evidence/time IDs، overlap، L40 ready. |
| 46 | شوک نوسان تحقق‌یافته | `storm_genesis_lessons_46_50.py · analyze_realized_volatility_shock` | زمینهٔ نوسان؛ non-directional | OHLCV history؛ کندل بسته، منبع واحد و timestamp یکتا/فاصله‌دار. |
| 47 | پراکندگی Funding بین صرافی‌ها | `storm_genesis_lessons_46_50.py · analyze_funding_dispersion` | زمینهٔ Funding؛ non-directional | Funding APIs شش venue در app؛ interval یکسان، instrument و max time skew اجباری. |
| 48 | نسبت فشار لیکوییدیشن به OI | `storm_genesis_lessons_46_50.py · analyze_liquidation_oi_stress` | شاخص مشتق‌شده؛ no independent vote | خروجی L41 و L42؛ منبع/رویداد بازار تازه نیست؛ double-counting ممنوع. |
| 49 | پراکندگی عمق دفتر سفارش بین venueها | `storm_genesis_lessons_46_50.py · analyze_cross_venue_depth_fragmentation` | زمینهٔ نقدشوندگی؛ non-directional | Orderbook snapshots Binance/Bybit available؛ هم‌زمانی، venue مستقل و time skew لازم. |
| 50 | ممیزی نهایی ۱ تا ۴۹ | `storm_genesis_lessons_46_50.py · coordinate_lessons_1_to_49` | ممیز non-voting | L1–49 + L45؛ audit_ready only with complete provenance and no unresolved overlap. |
| 51 | ساختار منحنی سررسید قراردادهای آتی | `storm_genesis_lessons_51_55.py · analyze_futures_curve` | زمینهٔ ساختار futures؛ non-directional | دادهٔ تاریخی Spot/Perpetual موجود؛ dated futures curve feed تأیید نشده؛ contract ID، expiry، spot reference و زمان هم‌خوان لازم. |
| 52 | تمرکز حجم Spot بین venueها | `storm_genesis_lessons_51_55.py · analyze_spot_volume_concentration` | زمینهٔ تمرکز؛ non-directional | کندل/معاملهٔ چند venue؛ پنجرهٔ start/end یکسان و حجم معتبر؛ تمرکز به‌تنهایی wash trading نیست. |
| 53 | همبستگی بازده بین دارایی‌ها | `storm_genesis_lessons_51_55.py · analyze_cross_asset_correlation` | زمینهٔ correlation؛ non-directional | OHLCV چند نماد؛ timestamp مشترک و interval منظم؛ همبستگی causal نیست. |
| 54 | پنجرهٔ رویدادهای زمان‌بندی‌شده | `storm_genesis_lessons_51_55.py · analyze_scheduled_event_window` | زمینهٔ تقویمی؛ non-directional | Forex Factory calendar in V23؛ coverage_complete به policy/caller اعلام می‌شود؛ complete بودن تقویم مستقل تأیید نشده. |
| 55 | ممیزی نهایی ۱ تا ۵۴ | `storm_genesis_lessons_51_55.py · coordinate_lessons_1_to_54` | ممیز non-voting | L1–54 + L50؛ source/evidence/time/overlap + L50 readiness. |
| 56 | هویت و منشأ خبر | `storm_genesis_lessons_56_60.py · audit_news_articles` | کیفیت خبر؛ non-voting | CoinDesk و Cointelegraph RSS؛ SHA256 برای trace/dedup است، امضای ناشر یا حقیقت خبر نیست. |
| 57 | نگاشت خبر به دارایی | `storm_genesis_lessons_56_60.py · map_news_assets` | نگاشت context؛ non-voting | Alias registry V23؛ فقط alias صریح؛ نماد ناشناخته باید abstain/partial بماند. |
| 58 | خوشه‌بندی خبرهای بازنشرشده | `storm_genesis_lessons_56_60.py · cluster_syndicated_articles` | dedup خبر؛ non-voting | CoinDesk/Cointelegraph RSS؛ چند رسانه برای یک داستان چند رأی مستقل نیستند. |
| 59 | واکنش توصیفی قیمت پس از خبر | `storm_genesis_lessons_56_60.py · measure_closed_bar_news_reaction` | توصیف واکنش؛ non-voting | کندل‌های بسته‌شدهٔ market history؛ رابطهٔ زمانی، علیت/احتمال سود را ثابت نمی‌کند. |
| 60 | ممیزی مرحله‌ای ۱ تا ۵۹ و تجمیع ballotهای دامنه‌ای | `storm_genesis_lessons_56_60.py · coordinate_lessons_1_to_59` | هماهنگ‌کننده non-voting؛ ballotها را roll-up می‌کند | L1–59 و L40/L55؛ حداقل ۳ دامنهٔ غیرخنثی و نبود conflict؛ semantics فقط حمایت/مخالفت از بستهٔ شواهد است، نه جهت Long/Short. |
| 61 | سلامت و تازگی فید خبر | `storm_genesis_lessons_61_64.py · audit_news_feed_health` | کیفیت feed؛ non-voting | CoinDesk/Cointelegraph/Forex Factory feed metadata؛ stale fallback، unavailable و provider cache state باید جدا باشند. |
| 62 | اصلاحیه، به‌روزرسانی و پس‌گرفتن خبر | `storm_genesis_lessons_61_64.py · audit_article_lifecycle` | چرخهٔ عمر خبر؛ non-voting | Metadata lineage ناشر/RSS؛ در V23 فعلاً ناقص؛ RSS فعلی lineage کامل اصلاحیه/ابطال ندارد؛ Lesson62 به‌درستی partial. |
| 63 | Snapshot خبری بدون نگاه به آینده | `storm_genesis_lessons_61_64.py · build_point_in_time_news_snapshot` | audit point-in-time؛ non-voting | genesis_news_feed actual payload؛ SHA256 + cutoff زمانی؛ provider authenticity cryptographic نیست. |
| 64 | پل اخبار V23 به Genesis | `storm_genesis_lessons_61_64.py · bridge_news_to_genesis` | bridge metadata؛ non-voting، بدون ایجاد سیگنال | `/api/news/impact` returns news packet only؛ V23 route does not invoke runner; this lesson cannot make `full_curriculum_ready` by itself. |

## معماری رأی و نمره

- درس‌های ۲۰، ۲۵، ۳۰، ۳۵، ۴۰، ۴۵، ۵۰، ۵۵ و ۶۰ هماهنگ‌کننده/ممیزند؛ نباید هرکدام را به‌عنوان یک رأی مستقل اضافه شمرد. درس ۱۲ نیز aggregation داخلی است؛ درس ۱۵ گیت کیفیت، ۲۴ گیت Walk-forward، ۲۶ گیت یادگیری/کندل روز قبل است. درس ۴۲ neutral است و درس ۴۸ از ۴۱ و ۴۲ مشتق می‌شود، پس مشاهده/رأی تازه نیست.
- رأی‌های سمت‌دار در همهٔ درس‌ها یکسان نیستند. درس‌های ۳۱، ۳۶، ۴۱، ۴۳ و ۴۴ می‌توانند با سمت نامزد ارتباط صریح داشته باشند؛ بسیاری از درس‌ها فقط ریسک، کیفیت، context یا داده می‌سنجند. `supports/contradicts` بدون تفسیر role نمی‌تواند به Long/Short تبدیل شود.
- لایهٔ نهایی در Lesson 60 رأی دامنه‌ای درس ۴۰ را با خروجی‌های direction-aware درس‌های ۴۱، ۴۳ و ۴۴ roll-up می‌کند. شرط حداقل سه دامنهٔ غیرخنثی و نبود تعارض برقرار نشود، نتیجه `ABSTAIN` است. `SUPPORTS_EVIDENCE` به معنی صعودی/خرید نیست؛ یعنی شواهد از بستهٔ نامزد پشتیبانی می‌کنند.
- runner فعلی به‌صورت صریح `genesis_score=null`، `verdict=UNKNOWN`، `mode=SHADOW_ONLY` و `real_orders_enabled=false` را حفظ می‌کند. هیچ نمرهٔ معتبر ۱ تا ۱۰ و هیچ تأیید خرید/فروش کالیبره‌شده‌ای در production فعال نیست.

## ماتریس منابع و اتصال به برنامهٔ V23.0.334

| حوزه | منبع/فایل برنامه | شواهد واقعی موجود | اتصال به runner کامل Genesis |
|---|---|---|---|
| OHLCV و تاریخچه | `backend/historical.py` و `backend/data.py` | Binance Spot primary، fallback زنجیرهٔ provider، SQLite با source-specific rows و gap/conflict audit | **متصل نشده**؛ payload درس‌های ۲–۷، ۱۱، ۲۱، ۲۶–۲۸، ۳۲، ۴۶، ۵۳ باید adapter بخورد |
| Funding | `backend/funding.py` | Binance، Bybit، OKX، MEXC، Gate.io، Bitget؛ تابع `fetch_funding_history` | **متصل نشده**؛ درس‌های ۹، ۳۶، ۴۷ ورودی جدا می‌خواهند |
| Order book و معاملات زنده | `backend/storm_binance_spot_orderbook_stream.py` و `backend/storm_bybit_orderbook_stream.py` | Binance Spot depth/aggTrade؛ Bybit Spot/Linear/Inverse orderbook/publicTrade | **متصل نشده**؛ ورودی‌های درس‌های ۱، ۸، ۱۹، ۳۴، ۴۳، ۴۴، ۴۹ |
| Cross-venue و Bybit flow | `backend/storm_live_venue_confirmation.py`، `backend/storm_cross_venue_sequence.py`، `backend/storm_flow_intelligence.py` | مقایسهٔ Binance/Bybit Spot؛ تحلیل Bybit flow، OI، Funding و basis on-demand | **متصل نشده**؛ بخشی از داده برای ۹، ۱۴، ۲۲، ۳۹، ۴۲–۴۴ بالقوه قابل استفاده است |
| News | `backend/news.py` | CoinDesk RSS، Cointelegraph RSS، Alternative.me Fear & Greed، Forex Factory calendar | فقط بستهٔ خبر از `/api/news/impact`؛ خود این route `run_full_genesis_evidence` را صدا نمی‌زند |
| On-chain | هیچ provider زندهٔ تأییدشده در V23 پیدا نشد | کد L23 قرارداد داده را می‌سنجد؛ منبع واقعی در app مشخص نیست | **متصل نشده** |
| Social sentiment | provider live مشخص نشده | L17 adapter دارد؛ داده/منبع اجتماعی قابل ممیزی در V23 ثابت نشده | **متصل نشده** |
| Token unlock/supply | تقویم عرضهٔ چندمنبعی مشخص نشده | L18 adapter دارد؛ feed برنامه اثبات نشده | **متصل نشده** |
| Options volatility surface | feed اختیار معاملهٔ قابل استفاده در V23 مشخص نشده | L37 adapter دارد؛ call/put/expiry input نیازمند منبع | **متصل نشده** |
| Macro calendar | Forex Factory در `backend/news.py` | رویدادهای USD همراه first-seen metadata؛ تقویم کامل مستقل را اثبات نمی‌کند | L54 نیازمند multi-source coverage؛ ورودی کامل runner ندارد |

## دادهٔ آموزش کندل و مدل‌های موجود

بستهٔ `StormGenesis_Candles_Training_2026-11-27.zip` گزارش آموزش و ۷ مدل shadow را دارد، اما خود فایل خام `candles.sqlite3` داخل این بسته نیست؛ تنها نام، SHA-256 و گزارش آماری دیتاست درج شده است. گزارش داده را ۳۹۰٬۵۴۶ ردیف، ۱۹ نماد، ۵۵ سری منبع و بازهٔ ۲۹ آوریل ۲۰۲۲ تا ۲۷ نوامبر ۲۰۲۶ اعلام می‌کند. این دیتاست top-100 تاریخی نیست و تعدادی سری `legacy_unknown` دارند؛ ۲۰۱۵ تا ۲۰۲۱ هم پوشش ندارد.

این مدل‌ها فقط با ۱۳ ویژگی کندلی/بازده/نوسان ساخته شده‌اند و در گزارش `trained_shadow_candidate` هستند؛ نه مدل کامل ۶۴درسی. balanced accuracy تست در گزارش برای هفت مدل حدود ۰٫۳۴۵ تا ۰٫۳۸۷ است؛ این شاخص به‌تنهایی سودآوری پس از fee/slippage، drawdown، turnover، calibration یا robustness across regimes را نمی‌سنجد. برای نمونهٔ 5m→1h، accuracy تست ۰٫۳۶۸۴ است درحالی‌که majority baseline accuracy برابر ۰٫۳۷۸۶ است؛ پس تکیه به accuracy به‌عنوان تضمین برتری مجاز نیست.

## موانع تحویل P0/P1

1. **P0 — ادغام واقعی:** انتقال تمام ۱۴ ماژول Genesis (از جمله L1–55) و runner مرکزی از مخزن به بستهٔ نصب V23؛ ایجاد API مشخص برای اجرای نامزد Radar؛ اتصال ورودی‌های واقعی و خروجی audit به UI. در حال حاضر app ZIP فقط ماژول‌های audit/import و Lesson56–64 را دارد؛ هیچ runner کامل در آن نیست.
2. **P0 — adapters و provenance:** ساخت adapters واحد برای هر feed، شامل instrument identity، venue، source ID، evidence/event ID، observed/available timestamps، timeframe/interval، sequence continuity، cache/freshness و normalization. حذف یا قرنطینهٔ `legacy_unknown` قبل از آموزش/رأی.
3. **P0 — کندل روز قبل:** اتصال مدل آموزش pattern و مشاهدهٔ روزانهٔ بسته‌شدهٔ خود برنامه به Lesson26 و aggregator؛ دروازهٔ فعلی عمداً بدون هر دو باز نمی‌شود.
4. **P0 — اعتبارسنجی Walk-forward و هزینه:** ساخت outcome label واقعی با fee، spread، slippage، funding، borrow/impact در سمت نامزد، chronological split، purge/embargo، و گزارش economic metrics (expectancy، max drawdown، turnover، calibration، coverage، confidence intervals)؛ Lesson24 اکنون فقط validator است و score را fit نمی‌کند.
5. **P1 — منابع تکمیلی:** منبع مستقل برای on-chain، options، social sentiment، token unlock، stablecoin reserves/peg، lifecycle اصلاح/ابطال خبر و calendar multi-source. در صورت نبود feed باید abstain/partial بماند، نه مقدارسازی شود.
6. **P1 — مستندات:** مستند فردی برای درس‌های ۳۶ تا ۶۴ بسازیم؛ فعلاً فایل‌های lesson-by-lesson فقط تا ۳۵ وجود دارند و ۳۶–۶۴ صرفاً گروهی شرح داده شده‌اند.
7. **P1 — کنترل نسخه:** بستهٔ قدیمی `Curriculum_CodeBuild.zip` و lesson map قدیمی را از مسیر تحویل خارج کنیم تا فایل stale با branch `main` اشتباه نشود؛ برای هر build manifest و SHA ثبت شود.

## شروط آزادسازی برای معاملهٔ واقعی

هیچ‌کدام از این شروط با ۳۵۱ تست واحد به‌تنهایی تأیید نمی‌شود. آزادسازی فقط پس از موفقیت همهٔ موارد زیر: (الف) اجرای نصب‌شدهٔ V23 روی دادهٔ live؛ (ب) feed outage/stale/sequence gap/duplicate/clock-skew stress tests؛ (ج) full L1–64 audit trace per candidate؛ (د) historical replay با دادهٔ بدون lookahead؛ (هـ) walk-forward OOS چند پنجره و regime؛ (و) هزینهٔ معاملاتی واقعی و نتایج net-of-cost؛ (ز) paper trading و کنترل توقف/kill-switch؛ (ح) مانیتورینگ drift و rollback. پیش از آن خروجی باید `UNKNOWN/ABSTAIN` و paper-only بماند.

## منابع رسمی API که در مرحلهٔ بعدی adapterها باید دقیقاً با آن‌ها تطبیق داده شوند

- Binance Spot WebSocket diff-depth و ترتیب snapshot/update IDs: https://github.com/binance/binance-spot-api-docs/blob/master/web-socket-streams.md
- Binance USD-M Funding History: https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/market-data
- Bybit V5 Orderbook WebSocket snapshot/delta/update IDs: https://bybit-exchange.github.io/docs/v5/websocket/public/orderbook
- Bybit V5 public trade stream و taker side/trade ID: https://bybit-exchange.github.io/docs/v5/websocket/public/trade
- Bybit V5 Funding History: https://bybit-exchange.github.io/docs/v5/market/history-fund-rate

- Bybit standard orderbook omits RPI quotes; a separate RPI orderbook stream is documented. If V23 consumes only the standard stream, its depth is not the complete visible book: https://bybit-exchange.github.io/docs/v5/websocket/public/orderbook-rpi
- Bybit full orderbook is delta-only and must be seeded from a REST snapshot; update ID u is sequential inside a session, seq is monotonic but may skip values, and u=1 is a reset/reinitialization signal: https://bybit-exchange.github.io/docs/v5/websocket/public/full-ob
- Bybit funding history returns at most 200 records per request, and the settlement interval differs by symbol; pagination and funding interval normalization are required: https://bybit-exchange.github.io/docs/v5/market/history-fund-rate
- Gate futures contract metadata includes quanto_multiplier and funding_interval; funding_rate is a decimal ratio. Contract size/quanto multiplier must be applied before comparing notional across venues: https://www.gate.com/docs/developers/apiv4/en/futures/

این دفتر «ممیزی اولیهٔ ساختار و اتصال» است، نه تأیید آماده‌به‌معامله بودن. وضعیت رأی نهایی فعلی: **BLOCKED — `genesis_score=null`, `verdict=UNKNOWN`, `SHADOW_ONLY`.**

## اصلاح ممیزی provenance — ۲۹ نوامبر ۲۰۲۶

در بازبینی مسیر ساخت wrapper بین خروجی درس‌های ۳۱–۳۵ و ممیزی درس ۴۰، یک fallback ناامن پیدا شد: `available_at_ms` مفقود برای هر خروجی upstream با زمان اجرای runner جایگزین می‌شد. این مقدار می‌توانست یک مشاهدهٔ بی‌زمان را ظاهراً زمان‌دار نشان دهد. اصلاح انجام شد: زمان upstream فقط از همان نتیجهٔ upstream برداشته می‌شود؛ مقدار محاسبهٔ داخلی runner فقط برای coordinator خودساختهٔ درس ۳۵ مجاز است. برای درس ۳۱ تست منفی اضافه شد که نبود زمان دسترس‌پذیری را حفظ می‌کند و انتظار دارد درس ۴۰ `vote_ready=false` و `consensus_vote=ABSTAIN` بدهد.

- commit اصلاح runner: `539d4bd2af4627c79fc2d0470a5f36ee3033243f`
- commit regression test: `5d2347061cf3dbfe4ef5b18e17cec48dfa421baf`
- commit اصلاح توضیح نقش درس ۶۰ و جمع‌بندی: `d54e458dae27b2b59fe4febc5d1fdde3c04bca1b`
- GitHub Actions: **۳۵۲ passed**؛ run `46295787434`؛ نتیجهٔ ZIP Audit: success، run `46295787469`.

این اصلاح به معنی تکمیل اتصال برنامه نیست؛ فقط یک مسیر پنهان‌کردن کمبود timestamp را می‌بندد. وضعیت کلی رأی همچنان `BLOCKED / UNKNOWN / SHADOW_ONLY` است.


### اصلاح دوم در Lesson 1 — duplicate order-book levels

در `_parse_levels`، سطح‌های قیمت تکراری در یک سمت snapshot قبلاً با هم جمع می‌شدند. برای یک snapshot تجمیع‌شدهٔ واحد، تکرار قیمت می‌تواند حجم عمق را به‌طور مصنوعی زیاد کند؛ بنابراین کد اکنون تکرار را رد می‌کند و کل book را `invalid_levels` نگه می‌دارد، نه اینکه مقدارها را جمع بزند. تست regression برای تکرار در bids و asks اضافه شد.

- commit کد: `84c85501138c15c6b958539ae35c0d8bf19a7e33`
- commit تست: `30ef9955debaefd5c17d525169eada10e47767b4`
- GitHub Actions: **۳۵۳ passed**؛ run `46296321396`؛ ZIP Audit run `46296321411`: success.
- GitHub Actions: **۳۵۳ passed**؛ run `46296321396`؛ ZIP Audit run `46296321411`: success.



## ممیزی تازهٔ adapterهای Bybit در ZIP برنامه — ۲۹ نوامبر ۲۰۲۶

### یافتهٔ بحرانی دربارهٔ واحد قرارداد inverse

در سورس V23.0.334، دو مسیر `backend/storm_orderbook_delta.py` و `backend/storm_flow_intelligence.py` پیش از patch، اندازهٔ سفارش را برای همهٔ categoryها به شکل `price × size` به quote notional تبدیل می‌کردند. این برای قرارداد inverse اشتباه است: Bybit صراحتاً مقدار order/contract size در inverse را USD contract value تعریف می‌کند؛ برای linear، اندازه برحسب coin پایه است. در API Open Interest نیز Bybit نمونهٔ BTCUSD inverse را USD و BTCUSDT linear را BTC اعلام می‌کند. منبع رسمی: https://bybit-exchange.github.io/docs/v5/market/open-interest و https://bybit-exchange.github.io/docs/v5/market/instrument

### Patch محلی آماده‌شده و تست‌شده

Artifact: `TradingSignalAIPro_V23.0.334_BYBIT_INVERSE_UNIT_AUDIT_PATCH.zip`؛ در این بسته:
- inverse trade flow و book depth برحسب USD contract size محاسبه می‌شود، نه price × size.
- spot/linear با base quantity به quote notional تبدیل می‌شوند؛ quote currency برای مسیر زنده از `instruments-info` خوانده می‌شود.
- همان metadata برای baseCoin/quoteCoin/settleCoin و `fundingInterval` برحسب دقیقه استفاده می‌شود.
- funding rate خام fractional از درصد جداست و funding interval hardcode نشده.
- OI unit برای inverse = USD و برای linear = base coin quantity ثبت می‌شود.
- اگر metadata نرسد، کیفیت داده partial است؛ اگر quote currency برای جفتی معلوم نباشد، depth number بدون واحد منتشر نمی‌شود.
- midpoint با نیم‌جمع مقاوم در برابر overflow محاسبه می‌شود.
- standard orderbook Bybit شامل RPI نیست؛ patch این محدودیت را اعلام می‌کند، ولی RPI stream جداگانه هنوز به این محاسبه وصل نشده است. منبع رسمی: https://bybit-exchange.github.io/docs/v5/websocket/public/orderbook و https://bybit-exchange.github.io/docs/v5/websocket/public/orderbook-rpi

### آزمون محلی artifact

| آزمون | نتیجه |
|---|---:|
| Bybit flow، depth concentration، orderbook delta، orderbook stream | 24 passed |
| Cross-venue sequence/pattern، Genesis model/archive، news bridge | 36 passed |
| Funding-cost engine و perpetual funding trainer | 25 passed |
| **مجموع** | **85 passed** |

`compileall` و `node --check frontend/app.js` نیز موفق شدند. ZIP با `unzip -t` و SHA-256 تأیید شد.



### اصلاح تکمیلی پوشش Funding در Trainer

یک تفاوت بین دو مسیر پیدا شد: paper ledger تاریخچهٔ OKX و Bitget با بازهٔ بازشدن موقعیت بیش از ۹۰ روز را ناقص اعلام می‌کرد، ولی Trainer فقط سقف صفحه‌بندی را می‌سنجید. اکنون تابع مشترک `funding_history_complete(exchange, events, opened_at, end_at)` پنجرهٔ پوشش را نیز بررسی می‌کند و هر دو مسیر با آن کار می‌کنند. OKX در مستند رسمی حداکثر سه ماه تاریخچه می‌دهد؛ برای Bitget سقف cursor برابر ۱۰۰ صفحه است و برنامه سیاست محافظه‌کارانهٔ ۹۰ روز را اعمال می‌کند. regression integration هم تأیید می‌کند timeline صدروزهٔ OKX وارد train/backtest نمی‌شود.

### ماتریس واقعی API تاریخچهٔ Funding

| صرافی | فیلدهای endpoint تاریخچه | Mark Price همان لحظه؟ | وضعیت در adapter |
|---|---|---|---|
| Binance USD-M | fundingRate, fundingTime, markPrice | بله | تنها مسیر عمومی فعلی که Mark تاریخی همراه رویداد دارد؛ USDT-M linear |
| Bybit | fundingRate, fundingRateTimestamp | خیر | fundingInterval از Instruments Info، نه history |
| OKX | realizedRate, fundingTime | خیر | history حداکثر ۳ ماه؛ فاصله جاری از fundingTime تا nextFundingTime |
| Gate.io | t, r | خیر | funding_interval/mark_price از متادیتای فعلی قرارداد قابل دریافت است، نه mark تاریخی settlement |
| MEXC | fundingRate, settleTime, collectCycle | خیر | collectCycle ساعت به ثانیه تبدیل و با منشأ exchange_reported نگه‌داری می‌شود |
| Bitget | fundingRate, fundingRateTimestamp | خیر | interval وابسته به symbol و از Instruments endpoint |

نتیجه: نرخ و زمان تسویه بدون mark تاریخی برای cashflow واقعی کافی نیست. Public history فعلی فقط برای Binance USD-M این ورودی را کامل می‌دهد؛ پنج venue دیگر باید منبع historical mark-at-settlement مستقل و زمان‌هم‌تراز داشته باشند یا دفتر Funding با وضعیت ERROR/PARTIAL باقی بماند. منابع رسمی: https://developers.binance.com/docs/derivatives/usds-margined-futures/market-data/rest-api/Get-Funding-Rate-History ، https://bybit-exchange.github.io/docs/v5/market/history-fund-rate ، https://www.okx.com/docs-v5/en/#public-data-rest-api-get-funding-rate-history ، https://www.gate.com/docs/developers/apiv4/en/futures/#futures-market-historical-funding-rate ، https://mexcdevelop.github.io/apidocs/contract_v1_en/#get-funding-rate-history ، https://www.bitget.com/legacy-docs/uta/public/Get-History-Funding-Rate .

**مرز انتشار:** این patch در ZIP قابل دانلود آماده شده، اما این چهار سورس/تست V23 در درخت عمومی GitHub فعلی به شکل فایل‌های مستقل موجود نبودند؛ بنابراین نباید ادعا کرد که patch کد V23 در commit شاخهٔ main ادغام شده است. بستهٔ فعلی هم full Genesis runner یا اجرای زندهٔ ۶۴ درس را به V23 متصل نمی‌کند.

## به‌روزرسانی ممیزی کد و رأی — آخرین دور بررسی

### اصلاحات اجراشده و تست‌شده در شاخهٔ main

| محدوده | یافته و اصلاح |
|---|---|
| Runner / provenance | زمان available_at_ms مفقود در خروجی upstream دیگر با زمان فعلی runner پر نمی‌شود؛ نبود زمان واقعی به ABSTAIN منتهی می‌شود. |
| Lesson 1 | تکرار قیمت در همان سمت یک snapshot order book به‌جای جمع‌شدن، کل book را invalid_levels می‌کند تا عمق نقدینگی بادشده وارد تحلیل نشود. |
| Lesson 19 | حاصل‌ضرب price × quantity و جمع حجم‌های اجرایی finite-check می‌شوند؛ overflow باعث invalid_book و مسدودشدن برآورد اجرا می‌شود. |
| Lessons 31–33 | VWAP/auction weighted stats، expected shortfall و stablecoin peg-derived stats در overflow/NaN به invalid_data می‌روند. |
| Lessons 36–39 | Funding median، option skew/curve، liquidity recovery ratio و spot/perp basis finite-check دارند؛ مقدار غیرمتناهی اجازهٔ available نمی‌گیرد. |
| Lessons 41–44 | جمع liquidation notional، OI change، جمع عمق bid/ask و aggressor notional/imbalance در overflow به invalid_data می‌روند. |
| Lessons 46–49 | محاسبهٔ log return بدون overflow کردن نسبت میانی انجام می‌شود؛ funding dispersion، liquidation/OI ratio و cross-venue depth aggregation کنترل finite دارند. |
| Lesson 52 | مجموع حجم‌های گزارش‌شده و HHI/effective venue count finite و در محدودهٔ منطقی کنترل می‌شوند. |
| Lessons 59–60 | واکنش خبر فقط با کندل همان instrument و فقط برای خبرهای map‌شده به همان asset انجام می‌شود؛ رأی‌دهندگان side-aware باید یک candidate side و یک instrument مشترک داشته باشند؛ اختلاف یا نبودن شناسه موجب ABSTAIN است. |
| Lessons 61–64 | زمان آماده‌شدن snapshot از زمان آماده‌شدن منبع جدا شده؛ lifecycle اصلاح/ابطال اجباری شده؛ مقالات superseded/retracted از packet حذف می‌شوند؛ lifecycle ناقص به معنی packet-not-ready است. |

### رأی‌گیری — تعریف دقیق جاری

- رأی مستقل ۶۴گانه وجود ندارد. Lessons 12، 20، 25، 30، 35، 40، 45، 50، 55 و 60 نقش هماهنگ‌کننده، checkpoint یا audit دارند، نه ۱۰ رأی مستقل اضافه.
- Lesson 60 رأی‌های دامنه‌ای Lesson 40 را به همراه Lesson 41، 43 و 44 تجمیع می‌کند. Lesson 42 خنثی است؛ Lesson 48 مشتق‌شده از 41+42 است و رأی مستقل اضافه نمی‌کند.
- Lesson 31، 36، 41، 43 و 44 برای پشتیبانی/تناقضِ یک فرضیهٔ مشخص LONG یا SHORT به کار می‌روند. حالا candidate side و instrument ID آن‌ها باید هر پنج مورد موجود و یکسان باشد.
- SUPPORTS_EVIDENCE فقط می‌گوید شواهد با بستهٔ candidate همسو هستند؛ نه سیگنال خرید، نه Long، نه اجازهٔ معامله. CONTRADICTS_EVIDENCE هم لزوماً توصیهٔ Short نیست.
- در وضعیت فعلی genesis_score=null و verdict=UNKNOWN باقی می‌ماند؛ عدددهی ۱ تا ۱۰ تا زمان کالیبراسیون و walk-forward OOS مجاز نیست.

### محدودیت‌های زنده که هنوز حل نشده‌اند

1. RSS فعلی CoinDesk/Cointelegraph correction/retraction lineage قابل اتکایی ارائه نمی‌کند. بنابراین Lesson 62 ناقص و بستهٔ News Genesis غیرآماده می‌ماند، حتی اگر headline برای نمایش در UI وجود داشته باشد.
2. L54 تقویم کامل را از روی coverage_complete اعلام‌شدهٔ caller می‌پذیرد؛ کد خودش کامل بودن همهٔ رویدادهای تقویم را مستقلاً اثبات نمی‌کند.
3. L17 social sentiment و ضد-bot metrics، L18 token unlock/supply، L23 on-chain، L33 stablecoin reserves، L37 options surface و چند منبع دیگر هنوز provider زنده و احراز‌شدهٔ متصل به runner ندارند.
4. L41/L42/L43/L44/L48 و L38/L39/L51 هنوز به قرارداد نرمال‌سازی صریح واحدها، دستهٔ ابزار، quote currency، venue و بازهٔ هم‌زمانی بین feedها نیاز دارند. صرف یکسان بودن symbol کافی نیست؛ OI و liquidation، depth و notional را نباید بدون واحد مشترک با هم نسبت داد.
5. legacy_unknown باید از آموزش و رأی حذف/قرنطینه شود؛ دادهٔ تاریخی ۱۹ نماد و ۲۰۲۲–۲۰۲۶ جایگزین top-100 از ۲۰۱۵ نیست.
6. App ZIP هنوز به runner کامل متصل نیست؛ route فعلی خبر فقط panel/news packet می‌سازد. تا زمان انتقال تمام ۶۴ درس و ساخت adapters به برنامه، نتیجهٔ زندهٔ همهٔ درس‌ها در app تولید نمی‌شود.

### نتیجهٔ ممیزی محلی بستهٔ V23.0.334

در بستهٔ برنامهٔ استخراج‌شده، پوشهٔ backend/learning فقط این فایل‌های Genesis را داشت: README، audit/import، ماژول‌های 56–60 و 61–64 و مدل قدیمی؛ runner کامل و ماژول‌های 1–55 در بسته نصب‌شدنی نبودند. در backend/api.py، route مربوط به /api/news/impact مستقیماً build_news_alert(symbol) را صدا می‌زند و نتیجه را JSON می‌کند؛ هیچ فراخوانی به run_full_genesis_evidence در این route وجود ندارد.

تست‌های محلی قابل اجرا:
- ۸ فایل آزمون stream/orderbook/Genesis/news bridge: **۴۳ passed**.
- دو فایل آزمون funding-cost و trainer-perpetual funding: **۲۵ passed**.
- جمع این دو گروه: **۶۸ passed**.
- این‌ها تست‌های برنامه با fixture/mocks هستند؛ نه دریافت زندهٔ صرافی، نه Flask endpoint، نه E2E مسیر Radar → Genesis. در محیط بررسی Flask نصب نبود (ModuleNotFoundError)، بنابراین HTTP endpoint در این محیط اجرا نشد.

### اصلاح ویژهٔ lifecycle خبر

Lesson 62 اکنون فقط وقتی available می‌شود که برای همهٔ articleها lineage کافی وجود داشته باشد. در Lesson 64، هر article که توسط نسخهٔ اصلاحی supersede شده یا retracted شده، از packet فعال حذف می‌شود و فهرست شناسه‌های حذف‌شده نیز ثبت می‌شود. اگر provider اطلاعات lifecycle ندهد، headline می‌تواند برای نمایش باقی بماند اما news_packet_ready=false خواهد بود. این محدودیت برای RSS فعلی واقعی است و تا تعویض/تکمیل provider باز می‌ماند.

**وضعیت نهایی این دور:** code-level audit ادامه دارد؛ ۳۷۷ تست CI و ZIP Audit موفق‌اند؛ live exchange integration، full app runner، lifecycle feed، unit normalization، historical OOS/paper trading و calibrated score هنوز تحویل نشده‌اند. پس رأی معاملاتی نهایی صادر نمی‌شود و سیستم باید UNKNOWN / ABSTAIN / SHADOW_ONLY بماند.


## تکمیل ممیزی Funding و دفتر مالی V23 — ۲۹ نوامبر ۲۰۲۶

یک ضعف ایمنی در مسیر PnL پیدا و در ZIP patch اصلاح شد: اگر تاریخچهٔ صرافی Mark Price لحظهٔ تسویه را ارائه نکند، قیمت ورود دیگر جایگزین Mark Price واقعی نمی‌شود و cashflow تأییدشده ثبت نمی‌گردد. Funding engine به نسخهٔ funding-engine-v4-settlement-mark-required ارتقا یافته است. notional/cashflow در overflow نیز رد می‌شود.

MEXC در تاریخچهٔ Funding، collectCycle را برحسب ساعت می‌دهد؛ adapter اکنون آن را به funding_interval_seconds تبدیل و با funding_interval_source=exchange_reported نگه‌داری می‌کند. مقدار گمشده/نامعتبر حدس زده نمی‌شود.

### آخرین artifact برنامهٔ V23
- بسته: TradingSignalAIPro_V23.0.334_BYBIT_INVERSE_UNIT_AUDIT_PATCH.zip
- SHA-256: b1227cd0e5882717b68a33d06d1130ff34ed4df6e39a424f606c05b410ce8d6d
- آزمون‌ها: ۶۰ تست app + ۳۰ تست Funding/trainer = **۹۰ passed**.
- compileall و node --check موفق؛ unzip -t و SHA-256 تأیید شدند.
- Public history برای Binance USD-M نرخ، زمان و markPrice دارد؛ Bybit، OKX، Gate، MEXC و Bitget از endpointهای عمومی Funding history مورد استفادهٔ این adapterها Mark Price لحظهٔ تسویه را در همان رکورد نمی‌دهند. در نتیجه برای این پنج venue، paper funding cashflow تا اتصال mark-at-settlement مستقل incomplete باقی می‌ماند.
- این patch فقط یک artifact محلی قابل نصب است؛ فایل‌های app patch به‌صورت commit مستقل در main ثبت نشده‌اند. Full Genesis runner و همهٔ دروس همچنان به V23 ZIP/API متصل نشده‌اند.

## ممیزی تکمیلی درس ۱ — ۳۰ نوامبر ۲۰۲۶

- در `analyze_market_structure` هر ردیف معامله، در صورت داشتن `instrument_identity_key`، با هویت instrument ورودی تطبیق داده می‌شود؛ ردیف با هویت خالی یا متعلق به نماد دیگر وارد محاسبهٔ taker flow نمی‌شود. batch مخلوط به‌جای `available` وضعیت `partial` می‌گیرد و batch کاملاً متعلق به نماد دیگر با `instrument_mismatch` مشخص می‌شود.
- در `run_foundation` اجرای درس ۱ از نرمال‌سازی OHLCV جدا شد. نبود/خرابی کندل یا interval نامعتبر دیگر به‌تنهایی باعث حذف ارزیابی مستقل order book نمی‌شود؛ خروجی Lesson 1 در فیلد خودش حفظ می‌شود. این تغییر به معنی معتبر شدن Lessons 2–5 یا کامل بودن کل foundation نیست.
- تست‌های اختصاصی `tests/test_storm_genesis_market_structure.py`: **۳۰ تابع test**. تست خط لولهٔ foundation نیز اجرای Lesson 1 را بدون OHLCV بررسی می‌کند.
- GitHub Actions، run `46367242942` روی commit `bfe1cda9840cee13f2ec5a1aa086f2222ac71e86`: **۳۸۰ passed** با Python 3.11. اجرای موفق، تست کد با fixture است و feed زنده را تأیید نمی‌کند.
- محدودیت‌های باز: ماژول Lesson 1 خودش توالی snapshot/delta، sequence gap یا checksum صرافی را اثبات نمی‌کند؛ شناسهٔ batch همچنان metadata اعلام‌شده از caller است؛ و تحویل واقعی Binance/Bybit adapter به `foundation_payload` در مسیر production V23 هنوز تأیید نشده است. تا رفع این موارد، Lesson 1 فقط شواهد SHADOW_ONLY است و هیچ مجوز ورود معامله تولید نمی‌کند.


## ممیزی تکمیلی درس ۲ — ۳۰ نوامبر ۲۰۲۶

- اصلاح: `close_time_ms` فقط وقتی از `expected_interval_ms` مشتق می‌شود که کلید واقعاً غایب باشد. مقدار صریح `null` یا timestamp نامعتبر اکنون malformed محسوب می‌شود و کندل پذیرفته نمی‌شود.
- تست‌های رگرسیون افزوده‌شده: `test_normalizer_rejects_explicit_null_close_time_instead_of_deriving_it` و `test_normalizer_derives_close_time_only_when_field_is_absent`.
- GitHub Actions run `46369129354` روی commit `5e0fe73e3a05c158c1495203cc37478e0770d16a`: **۳۸۲ passed in 0.96s**.
- این موفقیت فقط unit/regression tests با fixture را اثبات می‌کند. دریافت زندهٔ Binance/fallback، تأیید sequence و صحت provider، و اجرای واقعی در مسیر V23 هنوز جداگانه باید انجام شود. وضعیت درس ۲: **CODE PASS / LIVE INTEGRATION BLOCKED / SHADOW_ONLY**.

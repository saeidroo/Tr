# آرشیو آموزش Storm Genesis — به‌روزرسانی تا پایان درس ۵۱

> **هدف:** حفظ پیوستگی آموزش و تصمیم‌های پروژه در گفتگوهای بعدی.  
> **وضعیت:** سند آموزشی/طراحی مفهومی؛ درج نام یک مغز یا ماژول به معنی پیاده‌سازی یا آموزش واقعی آن نیست.  
> **نسخه مبنا:** `V23.0.334` — این نسخه نباید افزایش یابد.

## ۱) قوانین ثابت پروژه

- نسخه مبنا `V23.0.334` ثابت بماند.
- تمام مدل‌ها و آزمایش‌های جدید `SHADOW_ONLY` هستند؛ سفارش واقعی ممنوع.
- وزن ۳۵٪ Radar تا پیش از آموزش مجدد، اعتبارسنجی، بررسی سازگاری و تست کامل متصل نشود.
- مدل پایه ۱۳ ویژگی بدون تغییر بماند؛ ویژگی‌های تازه فقط در مدل Extended مستقل آزمایش شوند.
- هیچ دانلود، آموزش، ممیزی یا اتصالی را انجام‌شده اعلام نکن مگر واقعاً اجرا و راستی‌آزمایی شده باشد.
- داده نامعلوم باید `UNKNOWN` بماند؛ حدس جای داده را نگیرد.
- حجم، قیمت، جریان ناخالص، جریان خالص، ورود سرمایه جدید، OI و عرضه استیبل‌کوین مفاهیم جدا هستند.
- داده‌های آینده نباید وارد ویژگی‌های زمان تصمیم شوند.
- دارایی‌های حذف‌شده، شکست‌خورده و delisted در تاریخچه حفظ شوند تا Survivorship Bias رخ ندهد.
- داده صرافی‌ها/جفت‌ها را کورکورانه ادغام نکن؛ `venue`, `exchange`, `market_type`, `quote`, source و provenance حفظ شوند.
- USD، USDT و USDC بدون نرخ تبدیل و provenance معتبر یکسان فرض نشوند.
- کندل ساختگی برای پرکردن gap تولید نشود.

## ۲) وضعیت دیتابیس موجود طبق ممیزی قبلی

- فایل: `candles.sqlite3`
- ۳۹۰٬۵۴۶ کندل، ۱۹ نماد.
- بازه: ۲۰۲۲-۰۴-۲۹ تا ۲۰۲۶-۱۱-۲۷.
- تایم‌فریم‌ها: 5m، 15m، 1h، 4h.
- قیمت نامعتبر گزارش نشده؛ ۱۲ کندل حجم صفر داشته‌اند.
- برای آموزش چرخه کل بازار کافی نیست: پوشش ۲۰۱۵–۲۰۲۱، Top 100 تاریخی، دارایی‌های delisted، داده جریان سرمایه، ETF، مشتقات، order book، on-chain و macro به‌صورت جامع موجود نیست.
- نتیجه: فقط بعضی آزمون‌های محدود OHLCV ممکن‌اند؛ آموزش واقعی مدل چرخه کل بازار یا حافظه تاریخی Top 100 انجام‌شده محسوب نمی‌شود.

## ۳) مدل پایه گزارش‌شده

مدل `storm-genesis-historical-v2` با StandardScaler و LogisticRegression گزارش شده است:
- `class_weight=balanced`, `C=0.25`, `max_iter=2000`, `random_state=42`.
- ۱۳ ویژگی پایه:
  `ret_1, ret_3, ret_6, ret_12, ret_24, range_pct, body_pct, upper_wick_pct, lower_wick_pct, volatility_12, volatility_24, trend_efficiency_12, close_location`.
- برچسب‌ها: آستانه حرکت ۰٫۶۰٪ به‌علاوه هزینه ۰٫۲۰٪؛ مثبت برای حداقل +۰٫۸٪، منفی برای حداکثر -۰٫۸٪، و در غیر این صورت خنثی.
- پنجره ورودی ۲۴ کندل پیوسته؛ تقسیم زمانی ۷۰/۳۰ همراه purge.
- نتایج قبلی روی دیتابیس محدود balanced accuracy حدود ۰٫۳۴۵ تا ۰٫۳۸۷ در برابر baseline حدود ۰٫۳۳۳۳ گزارش شده‌اند؛ این نتایج مقدماتی‌اند و آمادگی عملیاتی را ثابت نمی‌کنند.

## ۴) مرور تاریخی بازار ۲۰۱۵ تا ۲۰۲۵

### ۲۰۱۵
- BTC از حدود ۳۱۴ دلار در ابتدای سال به حدود ۴۳۱ دلار در پایان سال رسید.
- نمونه قیمت ابتدای سال: BTC حدود ۳۱۴٫۲۵، XRP حدود ۰٫۰۲۴۳۹، LTC حدود ۲٫۶۹۹ دلار؛ پایان سال: BTC حدود ۴۳۰٫۵۷، ETH حدود ۰٫۹۳۳۵، XRP حدود ۰٫۰۰۶۰۴ و LTC حدود ۳٫۴۸ دلار.
- درس: رشد BTC به معنی رشد همه آلت‌کوین‌ها نیست؛ پروژه‌های شکست‌خورده باید در تاریخچه باقی بمانند.

### ۲۰۱۶
- هاوینگ ۹ ژوئیه، بلاک ۴۲۰٬۰۰۰؛ پاداش ۲۵ به ۱۲٫۵ BTC کاهش یافت.
- هک DAO و فورک اتریوم در ۲۰ ژوئیه؛ ETH و ETC از تاریخ فورک هویت مستقل دارند و نباید برای ETC تاریخچه مستقل ساختگی قبل از فورک ساخت.
- مفاهیم: `MARKET_REGIME`, `CROSS_ASSET_RELATIONSHIP`, `EVENT_DRIVEN_MARKET_BEHAVIOR`, `SECURITY_AND_TRUST_SHOCK`, `RELATIVE_STRENGTH_EXPANSION`, `ASSET_LIFECYCLE_INTELLIGENCE`.

### ۲۰۱۷
- ارزش بازار کل از حدود ۱۷ میلیارد دلار ابتدای سال به حدود ۶۱۲ میلیارد دلار پایان سال رسید؛ BTC تقریباً از ۹۶۳ به ۱۳٬۸۵۰ دلار و ETH از حدود ۸ به ۷۴۱ دلار رسید.
- ICOها، راه‌اندازی Binance، فورک BCH، ممنوعیت ICO چین و قراردادهای آتی BTC ساختار بازار را تغییر دادند.
- حجم گزارش‌شده بعضی صرافی‌ها با سیاست‌های بدون کارمزد یا معاملات ساختگی مخدوش بود.
- مغزها: `EXCHANGE_ECOSYSTEM_EXPOSURE`, `PUMP_ORIGIN_CLASSIFIER`, `VOLUME_INTEGRITY_BRAIN`, `BUBBLE_DETECTION_BRAIN`.

### ۲۰۱۸
- بازار وارد افت شدید پس از اوج دسامبر ۲۰۱۷ شد؛ BTC از حوالی ۱۹٫۵ هزار دلار تا محدوده چند هزار دلار پایین آمد.
- Coincheck، BitConnect، بحران ICO، همبستگی بالای آلت‌کوین‌ها با BTC و جنگ هش BCH/BSV از رخدادهای مهم بودند.
- افت قیمت را از شکست پروژه جدا کن: `HEALTHY`, `WEAKENING`, `ILLIQUID`, `ABANDONED`, `DELISTED`, `FAILED`, `UNKNOWN`.
- مغزها: `MARKET_CONTAGION_BRAIN`, `CROSS_ASSET_DEPENDENCY_BRAIN`, `CAPITAL_FLOW_PRESSURE_BRAIN`, `ASSET_FAILURE_PREDICTION_BRAIN`, `HASHRATE_COMPETITION`.

### ۲۰۱۹
- BTC حدود ۳٬۷۰۰ دلار ابتدای سال تا حدود ۷٬۲۰۰ دلار پایان سال رشد کرد، اما بسیاری از آلت‌کوین‌ها ضعیف‌تر بودند.
- BTC dominance در دوره‌هایی بالا رفت؛ دامیننس با سهم واقعی معاملات یا جریان سرمایه یکسان نیست.
- شایعه خرید بزرگ در آوریل علت تأییدشده حرکت نبود: `OBSERVED_EVENT` را از `CONFIRMED_CAUSE` جدا کن.
- پرونده wash trading نشان داد حجم گزارش‌شده می‌تواند گمراه‌کننده باشد.
- مغزها: `DOWNSIDE_RESILIENCE`, `EXPECTATION_VS_REALITY_BRAIN`, `LEADERSHIP_PERSISTENCE_BRAIN`, `MARKET_BREADTH_AND_CORRELATION_BRAIN`, `VOLUME_AUTHENTICITY_BRAIN`, `CAPITAL_ROTATION_BRAIN`.

### ۲۰۲۰
- سقوط ۱۲–۱۳ مارس و کاهش اهرم؛ ورود دارایی به صرافی الزاماً فروش نیست.
- سیاست پولی اضطراری فدرال رزرو، DeFi Summer، هاوینگ ۱۱ مه و رشد استیبل‌کوین‌ها مهم بودند.
- مغزها: `LEVERAGE_RISK_BRAIN`, `LIQUIDATION_CASCADE_BRAIN`, `EXCHANGE_FLOW_INTELLIGENCE`, `CRISIS_CORRELATION_BRAIN`, `MACRO_LIQUIDITY_BRAIN`, `SECTOR_ROTATION_BRAIN`, `SUPPLY_DEMAND_BRAIN`, `STABLECOIN_LIQUIDITY_BRAIN`.

### ۲۰۲۱
- چرخه چندبخشی DeFi، NFT، Gaming، Meme و توکن‌های اکوسیستم؛ رهبری بازار میان BTC، ETH و آلت‌ها جابه‌جا شد.
- سقوط مه با لیکوییدیشن اهرمی همراه شد؛ محدودیت استخراج چین باعث افت هش‌ریت و مهاجرت ماینرها شد.
- رشد ارزش بازار همراه افت حجم در برخی دوره‌ها نمونه واگرایی قیمت/حجم بود.
- مغزها: `MARKET_LEADERSHIP_ROTATION_BRAIN`, `LEVERAGE_CASCADE_DETECTION`, `MINER_NETWORK_STRESS`, `PRICE_VOLUME_DIVERGENCE_BRAIN`, `MULTI_SECTOR_INTELLIGENCE`, `SPECULATIVE_HYPE_DETECTION`.

### اواخر ۲۰۲۱ تا ۲۰۲۲
- تغییر سیاست پولی و افزایش بازده اوراق فشار بر دارایی‌های پرریسک را افزایش داد.
- فروپاشی Terra/UST نشان داد استیبل‌کوین الگوریتمی، وثیقه و حلقه بازخورد می‌توانند ریسک سیستمی بسازند.
- 3AC، Celsius، Voyager، BlockFi و FTX ضعف‌های طرف مقابل، اهرم پنهان، تمرکز وثیقه و جداسازی دارایی مشتری را آشکار کردند.
- Liquidity Crisis با Solvency Crisis فرق دارد؛ Proof of Reserves بدون بدهی‌ها کافی نیست.
- مغزها: `MACRO_REGIME_TRANSITION_BRAIN`, `STABLECOIN_DEPEG_RISK_BRAIN`, `FINANCIAL_CONTAGION_GRAPH_BRAIN`, `COUNTERPARTY_RISK`, `EXCHANGE_SOLVENCY_INTELLIGENCE`, `CUSTODY_SEPARATION_CHECK`.

### ۲۰۲۳
- بازیابی پس از FTX؛ شکست SVB در مارس باعث نگرانی درباره ذخایر USDC و depeg موقت شد.
- Shanghai/Capella برداشت استیکینگ ETH را ممکن کرد؛ برداشت الزاماً فروش نیست.
- پرونده‌های SEC علیه Binance و Coinbase ادعاهای حقوقی بودند، نه حکم نهایی.
- انتظار ETF، بازیابی SOL و چرخش سرمایه به بخش‌های مختلف بازار مهم بودند.
- مغزها: `RECOVERY_AUTHENTICITY_BRAIN`, `STABLECOIN_DEPEG_EARLY_WARNING`, `BANKING_CONTAGION_BRAIN`, `STAKING_UNLOCK_PRESSURE_BRAIN`, `ETF_EXPECTATION_AND_REAL_FLOW_BRAIN`, `CAPITAL_ROTATION_BRAIN`.

### ۲۰۲۴
- ETFهای Spot BTC در ژانویه تأیید شدند؛ حجم معاملات ETF با جریان خالص و AUM متفاوت است.
- هاوینگ ۲۰ آوریل پاداش را از ۶٫۲۵ به ۳٫۱۲۵ BTC کاهش داد؛ نصف‌شدن عرضه جدید به معنی دو برابر شدن قطعی قیمت نیست.
- ETFهای Spot ETH در ژوئیه معامله شدند؛ تقاضای BTC و ETH باید جدا مدل شود.
- تنش کلان اوت، انتخابات آمریکا، رشد XRP، فعالیت Meme Coinهای Solana و چرخش سرمایه مهم بودند.
- مغزها: `ETF_NET_FLOW_INTELLIGENCE`, `HALVING_SUPPLY_INTELLIGENCE`, `MINER_REVENUE_STRESS`, `GLOBAL_MACRO_STRESS_BRAIN`, `CAPITAL_ORIGIN_CLASSIFIER`, `MEMECOIN_LIFECYCLE_INTELLIGENCE`.

### ۲۰۲۵
- سیاست‌گذاری آمریکا و ذخیره BTC لزوماً خرید فوری بازار آزاد نبودند.
- ارتقای Pectra اتریوم ویژگی‌های فنی شبکه را تغییر داد؛ ارتقای فناوری الزاماً تقاضای فوری توکن ایجاد نمی‌کند.
- قانون GENIUS چارچوب پرداخت استیبل‌کوین را تغییر داد.
- عرضه استیبل‌کوین و حجم مشتقات می‌توانند رشد کنند، درحالی‌که ارزش کل بازار افت می‌کند.
- شوک اهرمی ۱۰ اکتبر برای تفکیک شوک برون‌زا از تشدید درون‌زای اهرم مهم است.
- مغزها: `POLICY_TO_CAPITAL_FLOW_BRAIN`, `SOVEREIGN_DIGITAL_ASSET_FLOW_BRAIN`, `NETWORK_FUNDAMENTALS_TO_MARKET_BRAIN`, `STABLECOIN_LIQUIDITY_INTELLIGENCE_V2`, `INSTITUTIONAL_TREASURY_FLOW_BRAIN`, `SYSTEMIC_LEVERAGE_COLLAPSE_BRAIN`.

## ۵) خلاصه درس‌های ۲۱ تا ۳۸

### درس ۲۱ — پامپ، دامپ و چرخه
- `PUMP_ORIGIN_CLASSIFIER`: organic demand، news-driven، liquidity shock و suspicious pattern را تفکیک کند؛ مشکوک بودن اثبات دستکاری نیست.
- `PUMP_AND_DUMP_RISK_BRAIN`: قیمت، حجم، نقدشوندگی، فعالیت اجتماعی و توزیع کیف‌پول.
- آزمون‌ها باید شامل دارایی‌های شکست‌خورده، تاریخچه کامل universe و عملکرد پس از هزینه باشند.

### درس ۲۲ — حافظه تاریخی
- چهار لایه: `EVENT_MEMORY`, `MARKET_BEHAVIOR_MEMORY`, `MARKET_CYCLE_MEMORY`, `OUTCOME_MEMORY`.
- Snapshot بازار و دارایی باید timestamp و provenance داشته باشد.
- شباهت آماری، ساختاری و توالی زمانی جدا هستند؛ شباهت گذشته تضمین آینده نیست.
- `HISTORICAL_MEMORY_DECAY_BRAIN` حافظه کوتاه‌مدت، میان‌مدت و بلندمدت را مدیریت کند.
- `OUT_OF_DISTRIBUTION_DETECTION_BRAIN`: `KNOWN_PATTERN`, `PARTIALLY_KNOWN_PATTERN`, `NOVEL_PATTERN`, `INSUFFICIENT_DATA`.

### درس ۲۳ — روابط پیشرو/پیرو
- Correlation هم‌حرکتی است و جهت یا علیت را ثابت نمی‌کند.
- Lead-Lag یعنی گذشته یک دارایی به پیش‌بینی دیگری کمک کند؛ Granger causality علیت واقعی را اثبات نمی‌کند.
- BTC، ETH، بازار، بخش، نقدینگی و macro باید به‌عنوان عوامل مشترک کنترل شوند.
- برای ۱۰۰۰ دارایی حدود ۴۹۹٬۵۰۰ جفت وجود دارد؛ Multiple Testing و FDR لازم است.
- شبکه پویا نقش‌های `INFORMATION_LEADER`, `LIQUIDITY_LEADER`, `VOLATILITY_TRANSMITTER`, `SHOCK_RECEIVER` را جدا کند.

### درس ۲۴ — SMART_MONEY_FLOW_BRAIN
- Trading Volume، Gross Flow، Net Flow و New Capital یکسان نیستند.
- Exchange inflow الزاماً فروش نیست؛ stablecoin issuance الزاماً خرید نیست؛ OI معادل پول نقد ورودی نیست.
- مسیرها: exchange، stablecoin، institutional/ETF، derivatives و on-chain.
- اجزای مهم: `FLOW_AUTHENTICITY_BRAIN`, `FLOW_PERSISTENCE_BRAIN`, `FLOW_TO_PRICE_IMPACT_BRAIN`, `CAPITAL_FLOW_CONFLICT_DETECTOR`.

### درس ۲۵ — انباشت و توزیع
- Wyckoff فازهای A تا E را توصیف می‌کند، اما این برچسب‌ها فرضیه‌اند.
- `OFI=(BuyVolume-SellVolume)/(BuyVolume+SellVolume)`.
- `OBI=(BidDepth-AskDepth)/(BidDepth+AskDepth)`؛ سفارش‌های نمایش‌داده‌شده ممکن است لغو شوند.
- تشخیص جذب، انباشت و توزیع واقعی به معاملات، aggressor side، عمق، اثر قیمت و پایداری نیاز دارد.
- OHLCV فقط proxy محدود است.

### درس ۲۶ — رفتار سفارش‌های بزرگ
- Parent order ممکن است به child orders شکسته شود؛ TWAP، VWAP، iceberg و smart routing الگوهای اجرایی‌اند.
- بدون شناسه parent نمی‌توان سفارش نهادی را قطعی شناخت.
- `ICEBERG_LIKE_REPLENISHMENT` فقط الگوی مشابه است، نه اثبات iceberg نهادی.
- یک سفارش بزرگ لغوشده به‌تنهایی spoofing نیست؛ الگوی تکراری، زمان‌بندی و اثر لازم است.

### درس ۲۷ — شکار نقدینگی و تله‌ها
- نواحی نقدینگی بالای سقف‌ها، زیر کف‌ها، equal highs/lows و اعداد رند تخمینی‌اند؛ محل دقیق stopها از OHLCV معلوم نیست.
- `BUY_SIDE_LIQUIDITY_SWEEP` و `SELL_SIDE_LIQUIDITY_SWEEP` عبور از نواحی احتمالی‌اند، نه اثبات دستکاری.
- Stop-loss cascade با liquidation cascade متفاوت است؛ افت OI به‌تنهایی اثبات liquidation نیست.
- بررسی نیازمند قیمت، زمان ماندگاری، حجم، OI، funding، liquidation feed، reclaim و تأیید چندصرافی است.

### درس ۲۸ — MARKET_EVENT_CAUSALITY_BRAIN
- توالی رخدادها و زنجیره علت احتمالی را بازسازی کند.
- Correlation با Causality یکی نیست؛ محرک اولیه را از عوامل تشدیدکننده جدا کن.
- timestamp خبر، رخداد و واکنش بازار باید مستقل باشند.

### درس ۲۹ — انتقال رژیم و چرخه
- رژیم‌ها ممکن است ناگهانی، تدریجی یا تکرارشونده تغییر کنند.
- تعریف رژیم در هر زمان فقط با اطلاعات در دسترس همان لحظه انجام شود.

### درس ۳۰ — MODEL_CONCEPT_DRIFT_AND_ADAPTATION_BRAIN
- Covariate Shift، Label Shift، Real Concept Drift، Feature/Schema Drift و Cross-Asset Relationship Drift متفاوت‌اند.
- drift می‌تواند abrupt، gradual، recurrent یا compound باشد.
- ADWIN، Page-Hinkley، CUSUM، KS، PSI و MMD ابزارهای ممکن با محدودیت‌اند.
- روند: detect → verify → diagnose → adapt → validate؛ Champion/Challenger و catastrophic forgetting guard لازم‌اند.
- ۱۳ ویژگی پایه ثابت؛ ویژگی‌های تازه در Extended جدا.

### درس ۳۱ — PREDICTION_RELIABILITY_AND_CONFIDENCE_BRAIN
- Probability، Confidence، Reliability و Uncertainty متفاوت‌اند.
- Aleatoric uncertainty از ذات بازار و Epistemic از محدودیت دانش مدل است.
- معیارها: Brier، Log Loss، ECE، Maximum Calibration Error؛ هیچ معیار واحد کافی نیست.
- احتمال جهت با سودآوری فرق دارد؛ Expected Value باید هزینه و slippage را لحاظ کند.
- مدل باید امکان abstain داشته باشد؛ Coverage و Selective Risk گزارش شوند.
- Reliability برداری از calibration، عملکرد تاریخی، کیفیت داده، regime match، OOD، توافق مدل‌ها و label maturity باشد.

### درس ۳۲ — PRE-MOVE_OPPORTUNITY_DISCOVERY_BRAIN
- کشف نامزد حرکت بزرگ پیش از حرکت، نه پیش‌بینی قطعی.
- نشانه‌ها: early buying pressure، quiet accumulation، relative strength، volume anomaly و volatility compression.
- حجم بالا می‌تواند فروش، wash trading یا رویداد باشد؛ جهت را نشان نمی‌دهد.
- فرصت بر اساس بردار شواهد رتبه‌بندی شود، نه وزن‌های حدسی.
- دیتابیس ۱۹ نمادی فقط proxyهای محدود OHLCV دارد.

### درس ۳۳ — MARKET_MOVE_ONSET_PREDICTION_BRAIN
- دقت جهت و زمان‌بندی جدا هستند.
- Time-to-Event/Survival Analysis و right censoring برای زمان رخداد.
- Hazard احتمال رخداد در بازه بعدی مشروط به رخ ندادن قبلی است.
- Triple Barrier اولین مرز لمس‌شده را برچسب می‌زند، نه لزوماً زمان دقیق onset.
- چرخه فرصت: WATCHLIST → PREPARATION → CONFIRMATION → MOVE_IN_PROGRESS → COMPLETED/INVALIDATED → EXPIRED/ARCHIVED.

### درس ۳۴ — BREAKOUT_CONFIRMATION_AND_MOVE_VALIDATION_BRAIN
- شکست تلاش‌شده، تأیید قیمت، retest، شکست پایدار و شکست ناموفق جدا هستند.
- پنج لایه: قیمت، حجم، نقدشوندگی، orderflow و تأیید بازار.
- کندل ناقص نباید شکست نهایی اعلام شود.
- حالت‌ها: `NO_BREAKOUT`, `BREAKOUT_ATTEMPT`, `PRICE_CONFIRMED`, `AWAITING_RETEST`, `RETEST_CONFIRMED`, `BREAKOUT_CONFIRMED`, `WEAKENING`, `FALSE_BREAKOUT`, `INVALIDATED`, `UNKNOWN`.

### درس ۳۵ — TREND_CONTINUATION_AND_MOVE_EXHAUSTION_BRAIN
- ادامه سالم، تضعیف، فرسودگی و برگشت روند تفکیک شوند.
- `ER_n=abs(P_t-P_{t-n})/sum(abs(P_i-P_{i-1}))`; نزدیک ۱ حرکت مستقیم‌تر است، نزدیک صفر نوسانی‌تر.
- واگرایی قیمت/حجم هشدار است، نه اثبات پایان روند.
- فرسودگی خریدار/فروشنده و توزیع احتمالی نیازمند معاملات و orderbook هستند.
- احتمال ادامه، فرسودگی و برگشت باید جداگانه کالیبره شوند.

### درس ۳۶ — CORRECTION_VS_REVERSAL_INTELLIGENCE
- Pullback، Correction، Reversal و Counter-trend rally متفاوت‌اند.
- عمق اصلاح نسبت به موج قبلی و ATR نرمال شود؛ فیبوناچی آستانه قطعی نیست.
- HH/HL در برابر LH/LL، شکست حمایت، retest و reclaim بررسی شوند.
- تایم‌فریم‌ها مستقل گزارش شوند؛ افت ۱۵ دقیقه‌ای لزوماً روند روزانه را معکوس نمی‌کند.
- وضعیت‌ها: `HEALTHY_PULLBACK`, `DEEP_BUT_VALID_CORRECTION`, `TIME_BASED_CONSOLIDATION`, `CORRECTION_UNDER_STRESS`, `POSSIBLE_TREND_REVERSAL`, `REVERSAL_CONFIRMED`, `UNKNOWN`.

### درس ۳۷ — RECOVERY_AUTHENTICITY_AND_DEAD_CAT_BOUNCE_BRAIN
- `DEAD_CAT_BOUNCE_CANDIDATE`, `EARLY_RECOVERY_CANDIDATE`, `CONFIRMED_RECOVERY` جدا باشند.
- کاهش فشار فروش با بازگشت تقاضای خرید یکسان نیست.
- Spot و derivatives، ETF net flow و ETF volume/AUM، stablecoin issuance و deployment جدا شوند.
- Breadth، relative strength، ساختار، پایداری زمانی و leverage risk بررسی شوند.
- ارکستراتور: BEAR_MARKET → SELLING_PRESSURE_DECAY → RELIEF_RALLY → EARLY_RECOVERY → STRUCTURE_RECOVERY → BROAD_MARKET_CONFIRMATION → SUSTAINED_RECOVERY → NEW_UPTREND_CANDIDATE.

### درس ۳۸ — EARLY_BULL_CYCLE_DETECTION_BRAIN
- هدف: تفکیک relief rally و recovery کوتاه از آغاز چرخه صعودی جدید.
- وضعیت‌ها: `BEAR_MARKET`, `SELLER_EXHAUSTION`, `ACCUMULATION_CANDIDATE`, `EARLY_RECOVERY`, `EARLY_BULL`, `BULL_EXPANSION`, `LATE_BULL_DISTRIBUTION`, `BEAR_TRANSITION`, `UNKNOWN`.
- BTC-led bull با broad crypto bull متفاوت است؛ رشد BTC مشارکت کل بازار را اثبات نمی‌کند.
- ETH/BTC، altcoin relative strength، BTC dominance، breadth، sector participation، Spot liquidity، ETF net flows، stablecoin deployment، derivatives leverage، macro و on-chain جدا بررسی شوند.
- HMM و Sparse Jump Model گزینه‌اند؛ برای تصمیم تاریخی فقط filtered probabilities مجازند. Smoothed probabilities با اطلاعات آینده برای backtest تصمیم‌گیری ممنوع‌اند.
- چرخه‌ها طول ثابت ندارند؛ الگوی چهارساله قانون قطعی نیست.
- احتمال‌ها تا آموزش و کالیبراسیون معتبر باید null بمانند.

## ۶) معماری و قواعد زمانی/اعتبارسنجی

فیلدهای زمانی مستقل:
- `observation_time`
- `event_time`
- `publication_time`
- `ingestion_time`
- `available_time`
- `bar_close_time`
- `outcome_end_time`

قواعد:
- ویژگی تصمیم فقط وقتی مجاز است که `available_time <= decision_time`.
- کندل ناقص مشخص شود و برای تأیید شکست نهایی به کار نرود.
- source، venue، exchange، market_type و quote حفظ شوند.
- gapها ثبت شوند؛ کندل ساختگی تولید نشود.
- تقسیم زمانی chronological، همراه purging و embargo برای افق‌های هم‌پوشان.
- ارزیابی walk-forward و خارج از نمونه، تفکیک‌شده برحسب رژیم، دارایی، افق و نقدشوندگی.
- معیارها: precision، recall، balanced accuracy، F1، Brier، Log Loss، ECE، false alarms، lead time، drawdown و net performance پس از fee/slippage.
- مدل باید بتواند abstain کند؛ داده ناکافی/OOD باید به UNKNOWN یا ABSTAIN برسد.

## ۷) زنجیره مغزهای آموزشی اصلی

- `HISTORICAL_PATTERN_MEMORY_BRAIN` — حافظه الگوهای تاریخی
- `CROSS_ASSET_CORRELATION_BRAIN` — همبستگی بین‌دارایی
- `CROSS_ASSET_LEAD_LAG_BRAIN` — روابط پیشرو/پیرو
- `SMART_MONEY_FLOW_BRAIN` — جریان پول
- `ACCUMULATION_DISTRIBUTION_INTELLIGENCE` — انباشت و توزیع
- `INSTITUTIONAL_ORDER_BEHAVIOR_BRAIN` — رفتار سفارش‌های بزرگ
- `LIQUIDITY_HUNT_AND_MARKET_TRAP_BRAIN` — شکار نقدینگی و تله
- `MARKET_EVENT_CAUSALITY_BRAIN` — زنجیره رخداد
- `MODEL_CONCEPT_DRIFT_AND_ADAPTATION_BRAIN` — تغییر مفهوم مدل
- `PREDICTION_RELIABILITY_AND_CONFIDENCE_BRAIN` — قابلیت اعتماد پیش‌بینی
- `PRE-MOVE_OPPORTUNITY_DISCOVERY_BRAIN` — کشف فرصت پیش از حرکت
- `MARKET_MOVE_ONSET_PREDICTION_BRAIN` — زمان آغاز حرکت
- `BREAKOUT_CONFIRMATION_AND_MOVE_VALIDATION_BRAIN` — تأیید شکست
- `TREND_CONTINUATION_AND_MOVE_EXHAUSTION_BRAIN` — ادامه و فرسودگی
- `CORRECTION_VS_REVERSAL_INTELLIGENCE` — اصلاح یا برگشت
- `RECOVERY_AUTHENTICITY_AND_DEAD_CAT_BOUNCE_BRAIN` — بازیابی واقعی یا جهش موقت
- `EARLY_BULL_CYCLE_DETECTION_BRAIN` — آغاز چرخه صعودی

## ۸) درس بعدی

### درس ۳۹ — `MULTI_SECTOR_CYCLE_INTELLIGENCE`

تشخیص چرخه‌های مستقل در بخش‌های بازار:
1. چرخه BTC و ETH.
2. چرخه DeFi.
3. چرخه Layer 1 و Layer 2.
4. چرخه Gaming و NFT.
5. چرخه Meme Coinها.
6. چرخه زیرساخت و توکن‌های اکوسیستم.
7. چرخه صرافی‌ها و توکن‌های وابسته.
8. تشخیص sector breadth و رهبران زودهنگام.
9. انتقال سرمایه میان بخش‌ها و تمایز جریان واقعی از رشد ارزش بازار.
10. آزمون تاریخی با universe همان زمان و حفظ پروژه‌های شکست‌خورده.

هدف: Storm فقط نگوید بازار صعودی است؛ مشخص کند هر بخش در چه مرحله‌ای از چرخه قرار دارد و آیا رهبری آن در حال تغییر است.

## ۹) منابع پژوهشی معرفی‌شده در درس‌ها

این‌ها مسیرهای مطالعه‌اند؛ ارجاع به آن‌ها به معنی تأیید تمام نتایج یا پیاده‌سازی در Storm نیست. پیش از استفاده عملی، تاریخ انتشار، روش، داده و دسترسی باید دوباره بررسی شود.

- Cortese, Kolm & Lindström (2023), “What drives cryptocurrency returns? A sparse statistical jump model approach”, Digital Finance.
- Guo et al. (2024), پژوهش درباره cross-cryptocurrency return predictability، Journal of Economic Dynamics and Control.
- Carol Osler، گزارش‌های NY Fed درباره stop-loss orders و price cascades در FX؛ تعمیم به کریپتو نیازمند آزمون مستقل است.
- Silantyev (2019), “Order flow analysis of cryptocurrency markets”, Digital Finance.
- پژوهش‌های ۲۰۲۴–۲۰۲۶ درباره order flow، price formation، fragmented crypto markets و cross-impact.
- مطالعات calibration: Brier، Log Loss، ECE، Platt/Isotonic/Temperature scaling و conformal prediction برای سری زمانی.
- گزارش‌های CoinGecko، Binance Research، Glassnode، OECD، IMF، CBO و داده‌های ETF برای تاریخچه بازار؛ ارقام باید همراه روش‌شناسی و تفاوت venue تفسیر شوند.

## ۱۰) مرز ادعاها و وضعیت واقعی

| موضوع | وضعیت ثبت‌شده |
|---|---|
| آموزش مفهومی درس‌های ۲۱ تا ۳۸ | در این سند آرشیو شده |
| مرور تاریخی ۲۰۱۵ تا ۲۰۲۵ | یادداشت آموزشی گردآوری شده |
| پیاده‌سازی همه مغزهای پیشنهادی | تأیید نشده |
| آموزش واقعی Early Bull model | انجام نشده/تأیید نشده |
| آموزش واقعی Extended models | انجام نشده/تأیید نشده |
| Top 100 تاریخی و delisted کامل | در دیتابیس ممیزی‌شده موجود نیست |
| اتصال وزن ۳۵٪ Radar | ممنوع تا اعتبارسنجی کامل |
| سفارش واقعی | ممنوع |
| نسخه پروژه | V23.0.334 ثابت |

## ۱۱) دستور ادامه در گفتگوی بعدی

فایل را باز کن/در گفتگوی بعدی پیوست کن و بنویس:

> از آرشیو Storm Genesis ادامه بده؛ درس ۳۹ را شروع کن. نسخه V23.0.334 ثابت، Shadow-only و بدون تغییر ۱۳ ویژگی پایه.

درس ۳۹ باید از همین نقطه شروع شود و درس‌های قبلی از ابتدا تکرار نشوند. هر درس جدید باید هدف، معماری، داده لازم، محدودیت‌ها، ماژول‌ها، آزمون تاریخی و وضعیت واقعی پیاده‌سازی را جدا کند.


---

# الحاقیه به‌روزرسانی ۲۸ نوامبر ۲۰۲۶ — درس‌های ۳۹ تا ۵۱

> این الحاقیه، وضعیت قدیمی سند را تکمیل می‌کند. درس‌های ۳۹ تا ۵۱ در گفتگو به‌صورت آموزش و طراحی مفهومی ارائه شده‌اند؛ ثبت آن‌ها به معنی پیاده‌سازی، آموزش واقعی مدل یا تست نرم‌افزاری نیست.

## ۱۲) درس‌های ۳۹ تا ۵۱ — فهرست آموزش‌های تکمیل‌شده

### درس ۳۹ — MULTI_SECTOR_CYCLE_INTELLIGENCE
- چرخه‌های مستقل بخش‌های بازار و عضویت تاریخی هر بخش؛ DeFi، L1/L2، Gaming/NFT، Meme، زیرساخت و اکوسیستم صرافی‌ها.
- سنجش sector breadth، قدرت نسبی، رهبری زودهنگام و چرخش بین‌بخشی.
- رشد ارزش بازار، حجم معاملات و جریان واقعی سرمایه باید جدا باشند.
- عضویت بخش‌ها باید point-in-time باشد؛ پروژه‌های حذف‌شده حفظ شوند.

### درس ۴۰ — CROSS_SECTOR_CAPITAL_ROTATION_PREDICTOR
- تفکیک چرخش قیمت، نقدشوندگی، سرمایه، اطلاعات و فعالیت سفته‌بازانه.
- شبکه انتقال بین‌بخشی و روابط lead-lag؛ کنترل عوامل مشترک.
- پیش‌بینی مقصد احتمالی جریان با افق‌های مستقل؛ همبستگی علت را ثابت نمی‌کند.
- آزمون خارج از نمونه و ablation برای اثبات ارزش افزوده.

### درس ۴۱ — FUTURE_MARKET_LEADER_DISCOVERY_BRAIN
- کشف رهبران آینده قبل از رشد عمومی بازار.
- قدرت نسبی، مقاومت در افت، breadth، نقدشوندگی، پایداری رهبری و مرحله چرخه عمر.
- تفکیک leader در سطح بازار، بخش، نقدینگی و اطلاعات.
- رتبه‌بندی چندافقی، کنترل multiple testing/FDR و آزمون با universe تاریخی.

### درس ۴۲ — ASSET_LIFECYCLE_INTELLIGENCE_BRAIN
- چرخه عمر: birth، growth، maturity، leadership، decline، recovery و failure.
- سن پروژه، سن توکن، سن بازار و تاریخچه قابل‌معامله مفاهیم جدا هستند.
- مهاجرت توکن، rebrand، fork، تغییر قرارداد و شناسه دارایی باید lineage داشته باشند.
- delisting به معنی شکست قطعی نیست؛ دارایی‌های شکست‌خورده و حذف‌شده در داده باقی بمانند.
- survival analysis، censoring و outcomeهای نامعلوم لازم‌اند.

### درس ۴۳ — MARKET_MANIPULATION_AND_DECEPTION_INTELLIGENCE_BRAIN
- بررسی Wash Trading، Spoofing، Layering، Pump-and-Dump، دستکاری دفتر سفارش، دستکاری بین‌صرافی، ramping و liquidity illusion.
- خروجی‌ها: NORMAL، ANOMALY_DETECTED، SUSPICIOUS_PATTERN، HIGH_CONFIDENCE_MANIPULATION_INDICATOR، INSUFFICIENT_DATA.
- OHLCV به‌تنهایی spoofing، layering یا wash trading را اثبات نمی‌کند.
- شواهد مستقل، معاملات، order book، زمان‌بندی، venue و false-positive controls لازم‌اند.
- خروجی مدل ادعای اثبات قانونی نیست.

### درس ۴۴ — SYSTEMIC_MARKET_COLLAPSE_AND_EARLY_WARNING_BRAIN
- تفکیک market stress، systemic crisis، liquidity crisis، solvency crisis، contagion و common shock.
- گراف وابستگی دارایی، صرافی، وام‌دهنده، وثیقه، استیبل‌کوین، متولی، بازارساز و بانک.
- انتقال شوک از افت وثیقه به margin call، forced selling، withdrawal از نقدشوندگی و تشدید افت.
- شاخص‌ها: funding، OI، liquidation، exchange flows، withdrawal queue، depeg، depth، spread، utilization و counterparty exposure.
- OHLCV نمی‌تواند leverage یا ترازنامه طرف مقابل را دقیق آشکار کند.
- خروجی‌ها: NORMAL، ELEVATED_STRESS، SYSTEMIC_STRESS_CANDIDATE، CONTAGION_DETECTED، CRISIS_CONFIRMED، RECOVERY، UNKNOWN.
- آزمون تاریخی ۲۰۲۰، ۲۰۲۱، ۲۰۲۲، ۲۰۲۳ و ۲۰۲۵ به‌همراه دوره‌های بدون بحران.

### درس ۴۵ — GLOBAL_MACRO_LIQUIDITY_AND_MONETARY_POLICY_TRANSMISSION_BRAIN
- تفکیک policy rate، real yields، balance sheet، liquidity proxies، financial conditions و risk appetite.
- کانال‌های انتقال: نرخ تنزیل، دلار و نقدینگی، بازتوازن پرتفوی، هزینه تأمین مالی و جریان استیبل‌کوین.
- منابع عمومی بالقوه: Fed/FRED، Treasury، BLS، ECB، BIS، IMF و World Bank.
- زمان انتشار و available_time حیاتی است؛ داده‌های بازنگری‌شده نباید به گذشته نشت کنند.
- ارزش افزوده Macro باید در برابر Crypto-only و در آزمون walk-forward سنجیده شود.

### درس ۴۶ — GLOBAL_GEOPOLITICAL_RISK_AND_SUPPLY_CHAIN_TRANSMISSION_BRAIN
- تحلیل جنگ، تحریم، انرژی، تجارت، زنجیره تأمین تراشه/ASIC، اینترنت و زیرساخت؛ نه پیش‌بینی جنگ.
- پنج کانال: انرژی و استخراج، تراشه و ASIC، تحریم و محدودیت مالی، اینترنت و زیرساخت دیجیتال، اشتهای ریسک و جریان سرمایه.
- تفکیک threat، act، escalation و de-escalation؛ خبر منتشرشده لزوماً اطلاعات تازه برای بازار نیست.
- Event registry با وضعیت UNVERIFIED، REPORTED، CORROBORATED، OFFICIALLY_CONFIRMED، DISPUTED و RETRACTED.
- منابع حقوقی تحریم: OFAC، UN، EU و FATF؛ تطبیق هویت دقیق، بدون حدس.
- مسیرهای حمل‌ونقل و chokepointها باید با میزان مواجهه واقعی مرتبط شوند.
- شواهد hashrate به‌تنهایی علت ژئوپلیتیکی را ثابت نمی‌کند.
- آزمون incremental value: Crypto-only در برابر Crypto+Macro و Crypto+Macro+Geopolitical.

### درس ۴۷ — MULTI_BRAIN_CONFLICT_RESOLUTION_AND_EVIDENCE_FUSION_ENGINE
- حل شش نوع تعارض: جهت، افق، رژیم، کیفیت داده، قابلیت اعتماد و علیت.
- EVIDENCE_REGISTRY و EVIDENCE_DEPENDENCY_GRAPH برای provenance، زمان‌های مستقل، parent evidence و حذف دوباره‌شماری.
- BRAIN_DOMAIN_COMPETENCY_ENGINE: هر مغز فقط در حوزه تخصصی و شرایط اعتبارسنجی‌شده خود معتبر باشد.
- روش‌های قابل‌آزمایش: simple average، linear/log opinion pool، Bayesian Model Averaging، stacking، regime-conditional و dynamic model averaging.
- Meta learner فقط از out-of-fold predictions استفاده کند.
- GLOBAL_ABSTENTION_AND_UNCERTAINTY_ENGINE برای UNKNOWN، NO_CLEAR_SIGNAL، INSUFFICIENT_DATA و OUT_OF_DOMAIN.
- توضیح نهایی باید شواهد موافق/مخالف، وابستگی‌ها، داده مفقود و شروط تغییر نتیجه را نشان دهد.
- مقایسه base brain، simple ensemble و dependency-aware ensemble با walk-forward، purge و embargo.

### درس ۴۸ — MARKET_OPPORTUNITY_DISCOVERY_AND_PRIORITY_ENGINE
- تفکیک کشف فرصت، پیش‌بینی، رتبه‌بندی و قابلیت اجرای واقعی.
- نامزدها از PRE_MOVE، BREAKOUT، TREND_CONTINUATION، RECOVERY، RELATIVE_STRENGTH، SECTOR_ROTATION، EVENT_DRIVEN، LIQUIDITY_DISLOCATION و MEAN_REVERSION.
- بردار شواهد مستقل به‌جای امتیاز و وزن‌های دلخواه؛ hard constraints، Pareto frontier و ranking models به‌عنوان روش‌های قابل‌آزمایش.
- افق‌های ۱۵m، ۱h، ۴h، ۱d، ۷d، ۳۰d و ۹۰d جداگانه ارزیابی شوند.
- GROSS_OUTCOME از EXECUTABLE_NET_OUTCOME پس از fee، spread، slippage، funding و محدودیت فروش استقراضی جدا باشد.
- معیارها: Precision@K، Recall@K، NDCG@K، MAP، net expectancy، drawdown، turnover، capacity، coverage، calibration، lead time و FDR.
- universe باید point-in-time و شامل delistedها باشد؛ multiple testing و winner's curse کنترل شوند.

### درس ۴۹ — OPPORTUNITY_LIFECYCLE_AND_MONITORING_ENGINE
- چرخه وضعیت: DISCOVERED، ACTIVE، STRENGTHENING، WEAKENING، PAUSED، INVALIDATED، EXPIRED، CANCELLED و RECOVERY_REVIEW.
- تقویت فرصت با صعودی بودن یکسان نیست؛ فرصت نزولی نیز می‌تواند تقویت شود.
- انقضا، ابطال و توقف ناشی از نبود داده سه مفهوم جدا هستند.
- پایش زمان‌بندی‌شده و event-driven؛ پایش تغییر رژیم، drift، کیفیت داده و سلامت مدل.
- Deduplication بر اساس asset، venue، pair، opportunity type، horizon، زمان و dependency lineage.
- تاریخچه رویداد append-only و قابل بازسازی باشد؛ هیچ رویداد قبلی بازنویسی نشود.
- معیارها: detection delay، false/missed invalidation، duplicate alert rate، monitoring latency و coverage.

### درس ۵۰ — RISK_ADJUSTED_OPPORTUNITY_PORTFOLIO_ENGINE
- تشخیص فرصت مستقل در برابر فرصت‌های ظاهراً مستقل با عامل مشترک.
- شبکه‌های وابستگی عادی، downside و crisis جداگانه.
- سنجش volatility، drawdown، VaR، Expected Shortfall/CVaR، tail dependence و concentration.
- روش‌های آزمایشی: Equal Weight، Minimum Variance، Risk Parity، Minimum CVaR، Minimum Correlation، Robust Optimization و Cluster-Based Selection.
- محاسبه risk contribution، cluster/sector/venue concentration و ظرفیت اجرا.
- سناریوهای BTC crash، stablecoin depeg، exchange failure، liquidity collapse، derivatives cascade، geopolitical shock و combined crisis.
- ساخت Shadow Portfolio؛ وزن فرضی هرگز سفارش واقعی نیست.

### درس ۵۱ — PORTFOLIO_RISK_GOVERNANCE_AND_CAPITAL_PRESERVATION_BRAIN
- جداسازی Risk Prediction، Monitoring، Governance و Capital Preservation.
- سلسله‌مراتب اختیار: مغزهای پیش‌بینی پیشنهاد می‌دهند؛ حاکمیت ریسک می‌تواند محدود کند و هیچ مغز فرصت‌یاب نمی‌تواند محدودیت را لغو کند.
- محدودیت‌های کل ریسک، تمرکز دارایی/خوشه/بخش/صرافی، نقدشوندگی و drawdown.
- محاسبه peak-to-trough drawdown و تفکیک افت درون‌روزی، افت از قله و زیان نسبت به سرمایه اولیه.
- وضعیت‌ها: NORMAL، GUARDED، RESTRICTED، HALTED و RECOVERY_REVIEW.
- GLOBAL_RISK_KILL_SWITCH، hysteresis و confirmation window برای توقف و بازگشت پایدار.
- جداسازی market liquidity risk از counterparty/venue/custody/settlement risk.
- آزمون بحران ترکیبی و ثبت نسخه سیاست‌ها و audit log.
- HALTED در نسخه فعلی فقط ارزیابی پرتفوی سایه را متوقف می‌کند؛ سفارش واقعی وجود ندارد.

## ۱۳) جمع‌بندی تاریخی آموزش بازار
- مرور مفهومی تاریخ بازار از ۲۰۱۵ تا ۲۰۲۵ در آرشیو قبلی ثبت شده است.
- دوره‌ها و رخدادهای مهم: رشد و شکست پروژه‌ها، halvingها، ICO، DeFi، NFT، COVID crash، بحران‌های ۲۰۲۲، ETFها، استیبل‌کوین‌ها، سیاست پولی، شوک اهرمی اکتبر ۲۰۲۵ و تغییرات سیاست‌گذاری.
- جزئیات سال‌به‌سال در بخش ۴ این سند باقی است.
- این مرور آموزشی به‌تنهایی دیتاست point-in-time یا آموزش واقعی مدل محسوب نمی‌شود.

## ۱۴) چه چیزهایی هنوز آموزش داده نشده‌اند؟
### درس بعدی
- درس ۵۲ — MARKET_REGIME_ADAPTIVE_RISK_ENGINE: تنظیم سیاست ریسک متناسب با رژیم بازار، بدون تغییرات شتاب‌زده ناشی از نویز.

### موضوعات آموزشی پیشنهادی بعدی
این موارد هنوز درس تکمیل‌شده محسوب نمی‌شوند و باید به‌ترتیب طراحی شوند:
1. Portfolio Monitoring، Attribution و Performance Decomposition.
2. Execution Simulation و Realistic Market Impact (فقط شبیه‌سازی، بدون سفارش واقعی).
3. Data Acquisition، Point-in-Time Data Governance و Historical Universe Reconstruction.
4. Cross-Exchange Identity، Venue Mapping و Asset Lineage.
5. News/Event Data Integrity و point-in-time event backtesting.
6. On-chain، derivatives، order-book و ETF flow evidence با provenance و محدودیت دسترسی.
7. End-to-End Walk-Forward Validation، purging، embargo، FDR و model selection.
8. Model Registry، artifact versioning، reproducibility و rollback.
9. Shadow Deployment، monitoring، alert audit و failure recovery.
10. Final Radar Integration Gate؛ فقط بعد از تکمیل آموزش، داده، سازگاری، تست و پذیرش.

## ۱۵) کارهای اجرایی باقی‌مانده — جدا از آموزش مفهومی

### داده
- تهیه تاریخچه قابل‌استفاده از ۲۰۱۵ به بعد و بازسازی Top100 هر تاریخ.
- پوشش دارایی‌های delisted، شکست‌خورده، مهاجرت‌یافته و forkها با lineage صحیح.
- توسعه provenance برای source، venue، market_type، quote و exchange.
- دریافت داده‌های مکمل بازار، جریان سرمایه، مشتقات، order book، on-chain و macro؛ موارد فاقد داده UNKNOWN بمانند.
- کنترل مجوز و شرایط استفاده از داده‌ها؛ مسیر رایگان/عمومی اولویت دارد و CMC پولی در دسترس نیست.

### مهندسی و مدل
- بررسی اعمال واقعی عضویت تاریخی Top100 در loader؛ در وضعیت قبلی snapshot ذخیره می‌شد اما load_examples عضویت تاریخی را اعمال نمی‌کرد.
- رفع محدودیت loader انتخاب یک stream و فیلتر quote=USD و market_type=spot با حفظ تفکیک provenance.
- تکمیل point-in-time feature/label pipeline و timestampهای available_time.
- حفظ مدل پایه ۱۳ ویژگی؛ مدل‌های Extended مستقل بمانند.
- آموزش و اعتبارسنجی هر مدل با walk-forward، purge، embargo، calibration، OOD، ablation و گزارش شکست‌ها.
- ثبت تمام آزمایش‌ها و artifactها با نسخه داده، کد، مدل و تنظیمات.

### یکپارچه‌سازی و تحویل
- اتصال آزمایشی مغزها در محیط Shadow-only.
- آزمون تعارض شواهد، توقف حفاظتی، بازیابی و قابلیت بازسازی تصمیم.
- آزمون عملکرد و پایداری؛ هیچ اتصال به Radar پیش از عبور از gateهای پذیرش.
- هدف ۳۵٪ Radar فقط یک هدف آتی است، نه وضعیت فعلی.
- هیچ سفارش واقعی و هیچ تغییر نسخه از V23.0.334 مجاز نیست.

## ۱۶) وضعیت واقعی و مرزبندی ادعاها تا این نقطه

| موضوع | وضعیت |
|---|---|
| مرور تاریخی ۲۰۱۵–۲۰۲۵ | آموزش/یادداشت مفهومی |
| درس‌های ۲۱ تا ۵۱ | آموزش مفهومی و طراحی معماری |
| درس‌های ۱ تا ۲۰ | در این آرشیو جزئیات مستقل و قابل‌تأیید ندارند؛ باید از تاریخچه قبلی بازیابی شوند |
| پیاده‌سازی تمام مغزهای ۲۱ تا ۵۱ | انجام نشده/تأیید نشده |
| آموزش واقعی همه مدل‌های جدید | انجام نشده/تأیید نشده |
| تست یکپارچه درس‌های ۳۹ تا ۵۱ | انجام نشده |
| دیتابیس تاریخی Top100 از ۲۰۱۵ | موجود و کامل نیست |
| پوشش کامل delistedها | موجود و کامل نیست |
| ۱۳ ویژگی مدل پایه | باید بدون تغییر بمانند |
| مدل‌های Extended | مستقل از مدل پایه |
| نسخه نرم‌افزار | V23.0.334 ثابت |
| وضعیت اجرا | SHADOW_ONLY |
| سفارش واقعی | ممنوع |
| اتصال وزن ۳۵٪ Radar | تا تکمیل اعتبارسنجی و پذیرش ممنوع |

## ۱۷) دستور ادامه
- نقطه ادامه آموزش: درس ۵۲ — MARKET_REGIME_ADAPTIVE_RISK_ENGINE.
- درس‌های ۳۹ تا ۵۱ را از ابتدا تکرار نکن.
- هر درس جدید باید با پژوهش به‌روز، منابع معتبر، معماری، داده لازم، محدودیت‌ها، آزمون‌ها و وضعیت واقعی ارائه شود.
- هر بار که درس تکمیل شد، همین آرشیو GitHub با الحاقیه نسخه‌دار به‌روزرسانی شود.
- نسخه V23.0.334، مدل پایه ۱۳ ویژگی، SHADOW_ONLY و ممنوعیت اتصال زودهنگام Radar ثابت بمانند.


## ۱۸) درس ۵۲ — MARKET_REGIME_ADAPTIVE_RISK_ENGINE
تاریخ ثبت: ۲۰۲۶-۱۱-۲۸
وضعیت: آموزش مفهومی تکمیل شد؛ پیاده‌سازی، آموزش مدل، backtest و اتصال اجرایی انجام/تأیید نشده است.

### هدف و مرزبندی
ساخت موتور سیاست‌گذاری ریسک که محدودیت‌ها و سطح احتیاط را با وضعیت بازار تطبیق دهد، بدون آنکه برچسب رژیم را به سیگنال جهت معامله تبدیل کند. نسخه V23.0.334 ثابت؛ SHADOW_ONLY؛ مدل پایه ۱۳ ویژگی دست‌نخورده؛ مدل Extended مستقل؛ هیچ اتصال Radar یا سفارش واقعی مجاز نیست.

### اصل طراحی: رژیم چندبعدی است
رژیم را به یک برچسب Bull/Bear یا یک scalar تقلیل نده:
- Direction/structure: صعودی، نزولی، خنثی، انتقالی.
- Volatility/tail risk: آرام، عادی، پرنوسان، شوک و ریسک دنباله‌ای.
- Liquidity/dependency: عمق و spread، نقدشوندگی، همبستگی و tail dependence.
- Systemic/exogenous stress: بحران venue، depeg، رویدادهای کلان/ژئوپلیتیک، فقط با provenance و زمان قابل‌دسترسی معتبر.
محورهای مستقل می‌توانند هم‌زمان وضعیت‌های متفاوت داشته باشند؛ Bull بودن مجوز افزایش ریسک نیست.

### ورودی‌ها و point-in-time
خانواده داده‌ها: بازده و ساختار قیمت؛ realized/downside volatility و tail quantiles؛ نقدشوندگی و وابستگی؛ رویدادهای بیرونی و شواهد counterparty/venue. زمان‌های event_time، published_at، ingested_at و available_at مستقل بمانند. Replay تاریخی فقط داده‌ای را مصرف کند که در همان زمان واقعاً در دسترس بوده است. فقدان داده UNKNOWN است، نه CALM. OHLCV به‌تنهایی عمق واقعی، جریان سرمایه، سفارش پنهان، ترازنامه صرافی یا leverage دقیق را اثبات نمی‌کند.

### روش‌های تشخیص رقیب
- Robust statistical thresholds به‌عنوان baseline قابل‌توضیح.
- HMM/Markov switching برای احتمال حالت و انتقال.
- Change-point detection برای تغییر ساختاری.
- Smooth-transition برای گذار تدریجی.
- Hierarchical/adaptive regime models برای لایه‌های محلی و کلان؛ فقط در صورت توجیه داده‌ای.
خروجی احتمالات رژیم و عدم‌قطعیت باشد، نه صرفاً class قطعی. معنای حالت‌ها پس از fit باید با توزیع‌های شرطی و شواهد تفسیر شود. HMM به‌خودی‌خود تضمین‌کنندهٔ رژیم واقعی نیست و امکان label switching، ناپایداری و بیش‌برازش وجود دارد.

### نگاشت مفهومی به سیاست ریسک
حالت‌های نمونه: CALM، NORMAL، STRESSED، CRISIS_CANDIDATE، CRISIS_CONFIRMED، TRANSITION، UNKNOWN.
- CALM/NORMAL: سیاست پایه؛ افزایش ریسک تنها با شواهد مستقل و gateهای موجود.
- STRESSED: بازبینی سقف مواجهه، tail risk، نقدشوندگی و dependency.
- CRISIS_CANDIDATE: محدودیت احتیاطی و تأیید مستقل؛ هنوز بحران قطعی نیست.
- CRISIS_CONFIRMED: محدودیت‌های شدیدتر طبق risk governance مصوب.
- TRANSITION: جلوگیری از افزایش ریسک تا روشن‌شدن وضعیت.
- UNKNOWN: عدم افزایش ریسک و ثبت دلیل کمبود شواهد.
هیچ درصد، multiplier یا وزن دلخواه تعیین نشود. حدود باید از سیاست مصوب، داده تاریخی و آزمون خارج‌ازنمونه استخراج شوند.

### ماشین حالت و کنترل نویز
چرخه نمونه: NORMAL → TRANSITION → STRESSED → CRISIS_CANDIDATE → CRISIS_CONFIRMED → RECOVERY_REVIEW → NORMAL/STRESSED.
کنترل‌ها: hysteresis (شرط ورود/خروج مجزا)، confirmation window، minimum dwell time و emergency override مبتنی بر شواهد مستقل و قواعد ازپیش‌مصوب. همه انتقال‌ها append-only audit شوند: state قبلی/جدید، posteriorها، شواهد، timestampها، reason codes و policy version.

### خروجی‌های مستقل ریسک
Exposure governance؛ tail-risk governance؛ liquidity governance؛ correlation/dependency governance؛ counterparty/venue governance؛ data-quality governance. موتور رژیم فقط پیشنهاد/محدودیت Shadow تولید می‌کند؛ اختیار نهایی محدودسازی در Risk Governance و Capital Preservation باقی می‌ماند.

### قرارداد خروجی پیشنهادی
هر ارزیابی شامل engine، project_version، mode، as_of، regime vector چندمحوره، posterior probabilities، transition state، policy version، risk controls، data_quality، UNKNOWN/OOD flags، reason_codes و execution_authority=NONE باشد. نمونه JSON در متن درس آموزشی است و داده یا خروجی واقعی پروژه محسوب نمی‌شود.

### آزمون‌های لازم پیش از پذیرش
1. Chronological walk-forward؛ 2. Purging و embargo؛ 3. Point-in-time replay؛ 4. Transition audit (false transitions، detection delay، dwell time)؛ 5. Risk outcome tests (VaR/ES exceedance، drawdown، tail loss و breaches)؛ 6. Ablation بین volatility-only، multi-dimensional و regime-aware policy؛ 7. Stress replay (BTC crash، stablecoin depeg، exchange failure، liquidity collapse، liquidation cascade، geopolitical shock)؛ 8. سنجش هزینه false alarms و فرصت‌های ازدست‌رفته.
معیارها: regime stability، transition precision/recall، detection delay، false transition rate، dwell time، VaR/ES exceedance، max drawdown، tail loss، policy breach count، recovery time، calibration، coverage و UNKNOWN/OOD rate.

### محدودیت داده فعلی پروژه
دادهٔ ۱۹ نمادی موجود و پوشش تاریخی محدود، برای اثبات رژیم کل بازار رمزارز کافی نیست. order book، flow، counterparty و macro/geopolitical history ممکن است ناقص یا unavailable باشند؛ در این شرایط UNKNOWN حفظ شود. آموزش مفهومی این درس به معنی پیاده‌سازی یا تست واقعی نیست.

### منابع پژوهشی درس ۵۲
- Ang, A. & Timmermann, A. (2012), “Regime Changes and Financial Markets”, Annual Review of Financial Economics 4, 313–337. DOI: 10.1146/annurev-financial-110311-101808. https://doi.org/10.1146/annurev-financial-110311-101808
- Moreira, A. & Muir, T. (2017), “Volatility-Managed Portfolios”, The Journal of Finance 72(4), 1611–1644. DOI: 10.1111/jofi.12513. https://doi.org/10.1111/jofi.12513
- Werge, N. (2021), “Predicting risk-adjusted returns using an asset independent regime-switching model”, Expert Systems with Applications. DOI: 10.1016/j.eswa.2021.115576. https://doi.org/10.1016/j.eswa.2021.115576
- “Data Driven Investment Strategies Using Bayesian Inference in Regime-Switching Models” (2025), Applied Stochastic Models in Business and Industry. DOI: 10.1002/asmb.70058. https://doi.org/10.1002/asmb.70058
- Basel Committee on Banking Supervision, Basel Consolidated Guidelines, RMA30 Stress testing (published 2026). https://www.bis.org/committees/bcbs/basel_consolidated_guidelines/module/rma/30
- “Comparative analysis of volatility proxies and regime-based asset allocation” (2026), Finance Research-related article. https://www.sciencedirect.com/science/article/pii/S105905602600479X
- Tampouris & Dritsaki (2026), “Adaptive Hierarchical Hidden Markov Models for Structural Market Change”, Journal of Risk and Financial Management 19(1), 15. DOI: 10.3390/jrfm19010015. https://doi.org/10.3390/jrfm19010015

### وضعیت پس از درس ۵۲
- درس ۵۲: آموزش مفهومی تکمیل شد.
- پیاده‌سازی در V23.0.334: انجام/تأیید نشده.
- آموزش واقعی مدل رژیم: انجام/تأیید نشده.
- آزمون تاریخی و walk-forward: انجام/تأیید نشده.
- اتصال Radar و وزن ۳۵٪: ممنوع تا عبور از تمام gateها.
- وضعیت اجرا: SHADOW_ONLY؛ سفارش واقعی ممنوع.
- درس بعدی: ادامه roadmap پس از درس ۵۲، بدون ادعای تکمیل موارد اجرایی.


## ۱۹) درس ۵۳ — PORTFOLIO_MONITORING_AND_PERFORMANCE_ATTRIBUTION_ENGINE
تاریخ ثبت: ۲۰۲۶-۱۱-۲۸
وضعیت: آموزش مفهومی تکمیل شد؛ پیاده‌سازی، محاسبه روی داده واقعی، backtest و پذیرش اجرایی انجام/تأیید نشده است.

### هدف و مرزبندی
پایش عملکرد پرتفوی فرضی و توضیح منبع بازده و ریسک؛ تفکیک measurement، attribution و appraisal. نسخه V23.0.334 ثابت؛ SHADOW_ONLY؛ بدون سفارش واقعی؛ بدون تغییر مدل پایه ۱۳ ویژگی؛ بدون اتصال زودهنگام Radar.

### سه لایه مستقل
- Performance Measurement: چه نتیجه‌ای حاصل شد؟ بازده، NAV، نوسان، افت، هزینه.
- Performance Attribution: نتیجه چگونه حاصل شد؟ بازار، بخش، دارایی، زمان‌بندی، هزینه و تصمیم‌ها.
- Performance Appraisal: آیا شواهد کافی برای ارزش افزوده پایدار وجود دارد یا نتیجه می‌تواند ناشی از شانس، رژیم بازار یا خطای داده باشد؟
بازده مثبت به‌تنهایی اثبات کیفیت مدل نیست.

### اجزای attribution
1. Market contribution؛
2. Sector contribution؛
3. Asset-specific contribution؛
4. Timing contribution؛
5. Execution-cost contribution؛
6. Risk contribution؛
7. Model/decision contribution پس از کنترل عوامل مشترک.
Return Contribution سهم اجزا از بازده مطلق را توضیح می‌دهد؛ Return Attribution بازده اضافه نسبت به benchmark را تجزیه می‌کند. این دو یکی نیستند.

### Benchmark governance
Benchmarkهای مستقل و ازپیش‌تعیین‌شده: BTC، market، sector، cash/zero-return reference و matched-risk. انتخاب باید متناسب با هدف، قابل‌اندازه‌گیری و point-in-time باشد. Universe امروز نباید برای تاریخ گذشته به‌کار رود. تغییر benchmark پس از مشاهده نتایج ممنوع؛ تفاوت benchmark attribution و strategy باید افشا شود.

### Gross/net و هزینه‌ها
چارچوب: R_net = R_gross - fees - spread - slippage - funding - market impact؛ در پیاده‌سازی ترتیب زمانی و دوباره‌شماری هزینه‌ها کنترل شود. Funding فقط برای ابزار مربوط اعمال شود. داده هزینه/عمق ناموجود صفر فرض نشود؛ UNKNOWN یا سناریوی هزینه با provenance ثبت شود. در Shadow همه هزینه‌ها تخمینی/شبیه‌سازی‌اند، نه هزینه واقعی معامله.

### شاخص‌های پایش
Net Return، Maximum Drawdown، Drawdown Duration، Sortino، Expected Shortfall، Turnover، Exposure Concentration، Benchmark-relative Return، Attribution Residual، Opportunity Capture، False Discovery Rate و Detection Lead Time. هیچ معیار منفردی معیار پذیرش نیست؛ sample size، multiple testing و هزینه‌ها باید کنترل شوند.

### Residual governance
اختلاف بین بازده اضافه و اثرهای توضیح‌داده‌شده به‌صورت ATTRIBUTION_RESIDUAL ثبت شود؛ آن را به زور به اجزای دیگر تخصیص نده. timestamp، قیمت‌گذاری، هزینه، universe، روش arithmetic/geometric، exposure ثبت‌نشده و خطای داده بررسی شوند. Residual ناموجه یا ناپایدار => ATTRIBUTION_INCOMPLETE و عدم ادعای performance attribution کامل.

### خروجی استاندارد
شامل engine، project_version، SHADOW_ONLY، hypothetical portfolio، benchmark_id، period، gross/net status، attribution vector، residual، risk metrics، data quality، appraisal status و execution_authority=NONE. مثال JSON در درس آموزشی است و داده یا artifact واقعی پروژه نیست.

### آزمون پذیرش
1. بازسازی NAV و cash flows؛ 2. gross/net و هزینه مستند؛ 3. reconciliation contribution + residual؛ 4. benchmark attribution ازپیش‌تعیین‌شده؛ 5. point-in-time universe و survivorship control؛ 6. chronological walk-forward، purging و embargo؛ 7. حساسیت به fee/spread/slippage/funding؛ 8. baseline و benchmark comparison؛ 9. گزارش جداگانه بر اساس رژیم و افق؛ 10. ثبت data/code/config/method versions.
معیار عبور: residual مهم پنهان نشود؛ هزینه و benchmark افشا شوند؛ Shadow با عملکرد واقعی یا تضمین سود اشتباه نشود.

### منابع پژوهشی درس ۵۳
- CFA Institute, Portfolio Performance Evaluation, 2026 curriculum. https://www.cfainstitute.org/insights/professional-learning/refresher-readings/2026/portfolio-performance-evaluation
- CFA Institute, Guide for Return Attribution Reporting, 23 November 2026. https://rpc.cfainstitute.org/research/reports/2026/guide-return-attribution-reporting
- CFA Institute, Guide for Return Attribution Reporting (PDF). https://rpc.cfainstitute.org/sites/default/files/docs/research-reports/guide-for-return-attribution-reporting_online.pdf
- GIPS Standards Handbook for Firms. https://www.gipsstandards.org/standards/gips-standards-for-firms/gips-standards-handbook-for-firms/
- CFA Institute, Overview of the Global Investment Performance Standards. https://www.cfainstitute.org/insights/professional-learning/refresher-readings/2026/overview-of-the-global-investment-performance-standards
- Nefedov (2026), “How Much Sharpe is Illusory? Quantifying Backtest Overfitting in Crypto Factor Strategies” (SSRN preprint; treat as preliminary research, not settled consensus). https://papers.ssrn.com/sol3/Delivery.cfm?abstractid=7350238
- “The diversification benefits of cryptocurrency factor portfolios: Are they there?” (2024). https://doi.org/10.1007/s11156-024-01260-w

### وضعیت پس از درس ۵۳
- آموزش مفهومی درس ۵۳: تکمیل شد.
- پیاده‌سازی و اجرای محاسبات در V23.0.334: انجام/تأیید نشده.
- Portfolio NAV و attribution واقعی: انجام/تأیید نشده.
- اعتبارسنجی تاریخی و walk-forward: انجام/تأیید نشده.
- اتصال Radar و وزن ۳۵٪: ممنوع تا عبور از تمام gateها.
- وضعیت اجرا: SHADOW_ONLY؛ سفارش واقعی ممنوع.
- درس بعدی roadmap: EXECUTION_SIMULATION_AND_REALISTIC_MARKET_IMPACT (فقط شبیه‌سازی).


## ۲۰) درس ۵۴ — EXECUTION_SIMULATION_AND_REALISTIC_MARKET_IMPACT
تاریخ ثبت: ۲۰۲۶-۱۱-۲۸
وضعیت: آموزش مفهومی تکمیل شد؛ پیاده‌سازی، اجرای replay، کالیبراسیون، مقایسه با fills واقعی و پذیرش اجرایی انجام/تأیید نشده است.

### هدف و مرزبندی
ساخت شبیه‌ساز Shadow برای تخمین قیمت اجرای فرضی، هزینه، market impact، latency، partial fill و no fill. هیچ سفارش واقعی یا اتصال اجرایی به صرافی مجاز نیست. نسخه V23.0.334 ثابت؛ SHADOW_ONLY؛ مدل پایه ۱۳ ویژگی دست‌نخورده؛ مدل Extended مستقل؛ اتصال Radar ممنوع تا پذیرش نهایی.

### تفاوت قیمت‌ها
Signal price، mid-price، arrival price و average fill price متفاوت‌اند. اجرای فرضی ممکن است چند سطح دفتر سفارش را مصرف کند و میانگین fill را از بهترین قیمت دور کند. snapshot قدیمی تضمین‌کننده قیمت قابل‌اجرا نیست.

### اجزای هزینه با تعریف بدون دوباره‌شماری
- Exchange fees؛
- bid-ask spread؛
- market impact (temporary/permanent)؛
- slippage نسبت به benchmark صریح؛
- latency/price movement؛
- partial-fill و opportunity cost؛
- funding/borrow فقط برای ابزار مربوط.
هر جزء باید benchmark price، فرمول، timestamp و شمول/عدم شمول اجزای دیگر را مشخص کند. اگر slippage از mid تا average fill حساب شده، spread و impact ممکن است داخل آن باشند؛ دوباره‌شماری ممنوع. دادهٔ هزینه ناموجود صفر فرض نشود؛ UNKNOWN/NOT_ESTIMABLE ثبت شود.

### سه سطح شبیه‌سازی
1. Bar-based OHLCV: baseline ساده؛ درون کندل، صف سفارش و عمق واقعی را نمی‌بیند.
2. Order-book snapshot: محاسبهٔ اجرای فوری با سطوح bid/ask؛ snapshot آینده یا stale ممنوع و تغییرات پس از snapshot پوشش داده نمی‌شود.
3. Event-driven LOB replay: بازسازی ترتیبی سفارش‌ها، لغوها، معاملات و تغییرات با timestamp؛ واقع‌گرایانه‌تر اما نیازمند داده granular، sequence و clock synchronization.
سطح مدل باید در خروجی اعلام شود؛ مدل ساده نباید به‌عنوان بازسازی واقعی معرفی شود.

### محاسبهٔ نمونه
برای خرید، حجم از بهترین Ask مصرف می‌شود و در صورت ناکافی بودن به سطوح بعدی می‌رود. مثال آموزشی: ۲ واحد در 100.10 و ۲ واحد در 100.20 => average fill=100.15 برای ۴ واحد؛ در برابر mid=100، اختلاف 0.15% پیش از fee. مثال، داده یا خروجی واقعی پروژه نیست.

### Market impact و execution risk
Temporary impact ممکن است پس از اجرا کاهش یابد؛ permanent impact می‌تواند پایدار بماند یا با اطلاعات جدید بازار اشتباه شود. چارچوب ورودی مدل: order size نسبت به depth، volatility، spread، liquidity و regime. مدل Almgren–Chriss هزینهٔ اجرا را در برابر ریسک تغییر قیمت طی زمان مبادله می‌کند: اجرای سریع هزینه فوری/impact بیشتری ممکن است داشته باشد؛ اجرای آهسته ریسک انتظار و تغییر قیمت بیشتری دارد. پارامترها باید per venue/pair/regime کالیبره شوند؛ ضریب ثابت عمومی ممنوع.

### Latency و fill states
شبیه‌سازی باید SUBMISSION_DELAY، EXCHANGE_PROCESSING_DELAY، BOOK_UPDATE_DELAY، PARTIAL_FILL، NO_FILL، CANCEL_REJECTED، PRICE_MOVED_BEFORE_FILL و ADVERSE_SELECTION را پشتیبانی کند. Marketable limit هم تضمین fill فوری ندارد. زمان دریافت snapshot، ارسال فرضی، پردازش، تغییر دفتر و fill از هم جدا باشند.

### خروجی استاندارد
شامل engine، project_version، SHADOW_ONLY، execution_type=SIMULATED، venue/symbol/market_type/quote، reference/arrival price، estimated fill، fill ratio، model tier، fees/spread/impact/latency/total cost، data quality، status، reason codes و execution_authority=NONE باشد. اگر داده ناکافی است status=NOT_SIMULATED و هزینه NOT_ESTIMABLE بماند. نمونه JSON درس آموزشی است و داده یا artifact واقعی نیست.

### آزمون پذیرش
1. ترتیب زمانی صحیح LOB replay؛ 2. جلوگیری از look-ahead و stale snapshots؛ 3. مقایسه fill با mid و arrival price؛ 4. سنجش اندازه سفارش نسبت به depth؛ 5. تفکیک رژیم‌های volatility/liquidity؛ 6. partial/no fill و latency tests؛ 7. مقایسه Bar-based و LOB replay؛ 8. اعتبارسنجی در برابر fills تاریخی دارای مجوز و provenance؛ 9. MAE/RMSE/bias/fill-ratio error/cost error؛ 10. گزارش جداگانه بر حسب venue، pair، market_type، order size و regime.
خطای بالا در بحران نباید در میانگین کل دوره پنهان شود. عدم دسترسی به order book/trades به معنی UNKNOWN یا محدودکردن مدل به سطح bar-based است، نه ساخت داده مصنوعی.

### اتصال معماری
Opportunity Discovery → Portfolio Risk Governance → Market Regime Adaptive Risk → Execution Simulation → Portfolio Monitoring → Attribution/Audit → Shadow Evaluation → Acceptance Gate. این زنجیره صرفاً معماری هدف است؛ اتصال اجرایی و Radar انجام/تأیید نشده است.

### منابع پژوهشی درس ۵۴
- Donnelly, R. (2022), “Optimal Execution: A Review”, Applied Mathematical Finance 29(3), 181–212. https://doi.org/10.1080/1350486X.2022.2161588
- Engle, R. & Ferstenberg, R. (2007), “Measuring and Modeling Execution Cost and Risk”. https://pages.stern.nyu.edu/~rengle/executioncost.pdf
- Aleti, S. & Mizrach, B. (2021), “Bitcoin spot and futures market microstructure”, Journal of Futures Markets 41(2), 194–225. https://doi.org/10.1002/fut.22163
- Angerer, M., Gramlich, M. & Hanke, M. (2021), “Order Book Liquidity on Crypto Exchanges”. https://cryptoassetlab.org/docs/CAL2021/Investments-and-trading_Angerer_Gramlich_Hanke.pdf
- Albers et al. (2022), “Fragmentation, Price Formation and Cross-Impact in Bitcoin Markets”, Applied Mathematical Finance. https://doi.org/10.1080/1350486X.2022.2080083
- “The good, the bad, and latency: exploratory trading on Bybit and Binance” (2025), Quantitative Finance. https://doi.org/10.1080/14697688.2025.2515933
- European Central Bank (2023), “Gauging the interplay between market liquidity and funding liquidity”. https://www.ecb.europa.eu/press/financial-stability-publications/fsr/special/html/ecb.fsrart202305_01~830184261b.en.html
- Maglaras, C., Moallemi, C. & Zheng, H. (2015), “Optimal execution in a limit order book and an associated microstructure market impact model”, Columbia Business School. https://business.columbia.edu/faculty/research/optimal-execution-limit-order-book-and-associated-microstructure-market-impact

### وضعیت پس از درس ۵۴
- آموزش مفهومی: تکمیل شد.
- پیاده‌سازی شبیه‌ساز در V23.0.334: انجام/تأیید نشده.
- Order-book replay و کالیبراسیون: انجام/تأیید نشده.
- آزمون تاریخی و مقایسه با fills: انجام/تأیید نشده.
- اتصال Radar و وزن ۳۵٪: ممنوع تا عبور از تمام gateها.
- وضعیت اجرا: SHADOW_ONLY؛ سفارش واقعی ممنوع.
- درس بعدی roadmap: DATA_ACQUISITION_POINT_IN_TIME_GOVERNANCE_AND_HISTORICAL_UNIVERSE_RECONSTRUCTION.


## ۲۱) درس ۵۵ — DATA_ACQUISITION, POINT_IN_TIME_GOVERNANCE_AND_HISTORICAL_UNIVERSE_RECONSTRUCTION
تاریخ ثبت: ۲۰۲۶-۱۱-۲۸
وضعیت: آموزش مفهومی تکمیل شد؛ ممیزی مجدد کد، تکمیل دیتابیس تاریخی، جمع‌آوری کامل داده و آزمون end-to-end در این درس انجام/تأیید نشده است.

### هدف و مرزبندی
تعریف زنجیرهٔ دادهٔ قابل‌ردیابی برای جلوگیری از look-ahead و survivorship bias و بازسازی universe تاریخی. نسخه V23.0.334 ثابت؛ SHADOW_ONLY؛ مدل پایه ۱۳ ویژگی بدون تغییر؛ Extended مستقل؛ هیچ سفارش واقعی یا اتصال زودهنگام Radar مجاز نیست.

### چهار زمان مستقل
- event_time: زمان وقوع رویداد/مشاهده در بازار یا جهان.
- published_at: زمان انتشار عمومی.
- ingested_at: زمان دریافت در سامانه.
- available_at: اولین زمان واقعی قابل استفاده برای تصمیم.
در صورت وجود باید effective/valid time و revision time نیز نگهداری شوند. قانون point-in-time: فقط رکوردهایی مجازند که available_at <= decision_time باشد. زمان انتشار با زمان ingest یا tradable/available یکسان فرض نشود.

### Historical Universe و survivorship
برای هر تاریخ، عضویت universe از snapshot همان زمان بازسازی شود؛ نه از فهرست امروز. ثبت listing/delisting، rank، market cap، source timestamp، exchange/instrument availability و وضعیت فعال/غیرفعال لازم است. هدف پروژه Top100 تاریخی از ۲۰۱۵ به بعد با حفظ delisted، failed، migrated و forked assets است. اگر snapshot تاریخی موجود نیست، رتبه یا عضویت گذشته حدس زده نشود و UNKNOWN/INSUFFICIENT_HISTORY ثبت شود.

### Identity و lineage
symbol شناسهٔ یکتا نیست. asset_id، instrument_id، venue_id، market_type و quote_asset جدا بمانند. جفت‌های یک دارایی در venueها یا quoteهای مختلف کورکورانه ادغام نشوند. مهاجرت قرارداد، rebrand، fork، redenomination و token swap با lineage و زمان اثر ثبت شوند. USDT/USDC بدون نرخ تبدیل point-in-time و provenance برابر USD فرض نشوند.

### لایه‌های داده
Raw immutable archive → source/provenance registry → normalization/identity mapping → point-in-time database → universe snapshots و market/event data → quality audit → point-in-time features → chronological validation. داده خام دست‌نخورده بماند؛ transformations نسخه‌بندی و قابل بازسازی باشند؛ هر رکورد به source و روش تبدیل قابل ردیابی باشد.

### منابع و محدودیت پوشش
- Exchange public archives/API: مستقیم و exchange-specific؛ پوشش جفت، زمان listing و عمق تاریخی محدود به همان venue است.
- CCXT و APIهای عمومی: ابزار جمع‌آوری از venueها؛ pagination، rate limits، gaps و عمق تاریخچه باید جداگانه کنترل شوند.
- CoinGecko: تاریخچه و metadata تجمیعی؛ عمق و granularity تابع پلن و پوشش تاریخی هر asset/venue است.
- CoinMarketCap: OHLCV historical API؛ دسترسی و نرخ/عمق داده تابع پلن و API key است؛ منبع رایگان نامحدود فرض نشود.
- آرشیوهای عمومی/جامعه‌محور: فقط پس از بررسی schema، coverage، provenance و license پذیرفته شوند.
هیچ داده‌ای بدون تأیید دانلود، وجود یا پوشش آن ادعا نشود. مجوز personal/research/commercial/redistribution جداگانه بررسی شود.

### Data Quality states
VALID، MISSING، STALE، DUPLICATE، CONFLICTING، INVALID، ESTIMATED و UNKNOWN. کندل مصنوعی برای پرکردن gap نساز؛ volume=0 را با missing یکی نکن؛ outlier را بدون audit حذف نکن؛ raw را overwrite نکن؛ اختلاف منابع را حفظ و conflict ثبت کن. قیمت و حجم quote باید با هویت بازار و conversion timestamp تفسیر شوند.

### طراحی تکمیلی پیشنهادی
ساختار موجود گزارش‌شده: genesis_assets، genesis_ohlcv، genesis_universe_snapshots، genesis_import_audit، genesis_data_issues. موجودیت‌های پیشنهادی برای بررسی schema پیش از هر تغییر: genesis_sources، genesis_instruments، genesis_asset_lineage، genesis_observations، genesis_revision_history، genesis_universe_membership و genesis_transformation_audit. این‌ها پیشنهاد معماری‌اند؛ وجودشان در کد فعلی تأیید نشده و نباید بدون ممیزی دوباره ساخته شوند.

### کنترل نشت اطلاعات
برای هر نمونه feature_available_at، decision_time و label_end_time نگهداری شود. داده‌ای که available_at آن بعد از decision_time است ممنوع. از رتبهٔ نهایی امروز برای universe گذشته، revision آینده برای بازسازی نسخهٔ اولیه، کندل هنوز بسته‌نشده و خبر منتشرشده بعد از تصمیم استفاده نشود. Purging نمونه‌های دارای label horizon هم‌پوشان و embargo در مرز split لازم است؛ split تصادفی برای این مسئله کافی نیست.

### نقشهٔ اجرایی
1. ممیزی مجدد schema و importer موجود، بدون تغییر.
2. فهرست منابع آزاد/مجاز و coverage/license matrix.
3. تثبیت identity و asset/instrument lineage.
4. بازسازی point-in-time universe و snapshots.
5. تکمیل provenance و timestampها.
6. کنترل کیفیت و conflict resolution.
7. point-in-time feature pipeline.
8. تست look-ahead و survivorship bias.
9. گزارش coverage برحسب asset/venue/timeframe/سال.
10. پذیرش مستقل پیش از آموزش گسترده و اتصال مغزها.

### معیار پذیرش
برای هر نمونه تاریخی باید اثبات شود دارایی در آن زمان عضو universe بوده؛ instrument و venue مشخص‌اند؛ داده قبل از تصمیم available بوده؛ source و transformation قابل ردیابی‌اند؛ missing/conflicting data پنهان نشده؛ delisted/failed assets حذف نشده‌اند؛ و هیچ اطلاعات آینده وارد featureها نشده است. تا آن زمان DATA_GOVERNANCE_INCOMPLETE و توقف ادعای آموزش market-wide الزامی است.

### محدودیت فعلی پروژه
دادهٔ قبلاً ممیزی‌شده حدود ۱۹ نماد و عمدتاً از ۲۰۲۲ به بعد است و برای اثبات Top100 از ۲۰۱۵ کافی نیست. importer موجود snapshotها را ذخیره می‌کند اما گزارش قبلی نشان می‌دهد عضویت تاریخی Top100 هنوز در load_examples اعمال نشده بود. این مورد نیازمند ممیزی و اصلاح جداگانه است؛ در این درس اصلاح کد انجام نشده است.

### منابع پژوهشی و فنی درس ۵۵
- CoinGecko, Best Historical Crypto Data APIs (updated 13 Nov 2026; vendor-authored guide, verify plan-specific claims in API docs). https://www.coingecko.com/learn/best-historical-crypto-data-apis
- CoinGecko API documentation / historical data FAQ. https://www.coingecko.com/en/api/
- CoinGecko, How to Choose Crypto Data API (updated 23 Nov 2026). https://www.coingecko.com/learn/how-to-choose-crypto-data-api
- CoinMarketCap Pro API, OHLCV Historical v5 documentation. https://coinmarketcap.com/api/documentation/pro-api-reference/cryptocurrency
- Wang (2026), “Point-In-Time Data Integrity in Quantitative Equity Research: A Reproducible Framework for Eliminating Look-Ahead Bias” (SSRN working paper; preliminary). https://papers.ssrn.com/sol3/papers.cfm?abstract_id=7183438
- “Point-In-Time Backtesting of Momentum-Trend Equity Strategies: A Formal Bias Taxonomy…” (2026; methodological paper). https://www.mdpi.com/2227-7390/14/12/2182
- CRYPTEX Dataset report (2024), fine-grained cryptocurrency pricing data and acquisition limitations. https://datasys.cs.iit.edu/reports/2024_IIT-CRYPTEX-report.pdf
- Crypto market data vendor coverage comparison (2026; secondary source, use for discovery rather than authoritative verification). https://aperiodic.io/compare?metric=derivative_price

### وضعیت پس از درس ۵۵
- آموزش مفهومی: تکمیل شد.
- ممیزی مجدد schema/importer: انجام/تأیید نشده.
- تکمیل Top100 تاریخی از ۲۰۱۵: انجام/تأیید نشده.
- تکمیل delisted/failed/migrated lineage: انجام/تأیید نشده.
- Point-in-time feature pipeline و leakage tests: انجام/تأیید نشده.
- اتصال Radar و وزن ۳۵٪: ممنوع تا عبور از تمام gateها.
- وضعیت اجرا: SHADOW_ONLY؛ سفارش واقعی ممنوع.
- درس بعدی roadmap: CROSS_EXCHANGE_IDENTITY_VENUE_MAPPING_AND_ASSET_LINEAGE؛ پس از آن News/Event Data Integrity و سپس on-chain/derivatives/order-book/ETF flow provenance.


## ۲۲) درس ۵۶ — CROSS_EXCHANGE_IDENTITY_VENUE_MAPPING_AND_ASSET_LINEAGE
تاریخ ثبت: ۲۰۲۶-۱۱-۲۸
وضعیت: آموزش مفهومی تکمیل شد؛ ممیزی schema، پیاده‌سازی identity resolver، نگاشت کامل venueها و آزمون end-to-end انجام/تأیید نشده است.

### هدف و مرزبندی
ساخت هویت پایدار و قابل‌ردیابی برای دارایی، قرارداد توکن، ابزار معاملاتی و محل معامله؛ جلوگیری از ادغام اشتباه نمادهای مشابه و جلوگیری از مخلوط‌شدن بازارهای spot، futures، swap، linear و inverse. نسخه V23.0.334 ثابت؛ SHADOW_ONLY؛ مدل پایه ۱۳ ویژگی دست‌نخورده؛ مدل‌های Extended مستقل؛ سفارش واقعی ممنوع.

### اصل بنیادین: Symbol شناسه نیست
نماد معاملاتی به‌تنهایی هویت یکتا نیست. شناسه داخلی بازار در هر صرافی معنا دارد و ممکن است بین صرافی‌ها متفاوت باشد؛ unified symbol نیز از native market id جداست. حتی نماد یکسان می‌تواند متعلق به پروژه‌های متفاوت باشد. از نام، ticker، لوگو یا شباهت قیمت به‌تنهایی برای ادغام استفاده نشود. شناسه پایدار ارائه‌دهنده مانند CMC ID یا CoinGecko ID کمک‌کننده است، اما باید provider namespace و تاریخ اعتبارش نگهداری شود و جایگزین شواهد قرارداد/شبکه و lineage نیست.

### پنج سطح هویت
1. asset_id: هویت اقتصادی/پروژه‌ای دارایی.
2. token_instance_id: نمونه توکن روی یک شبکه؛ شامل chain namespace و contract address.
3. instrument_id: ابزار معاملاتی مشخص، مانند جفت spot یا قرارداد مشتقه.
4. venue_id: صرافی/محل معامله و محیط بازار.
5. market_version_id: نسخه زمان‌مند مشخصات ابزار، برای تغییر نماد، tick size، settlement یا قرارداد.

Aliasها باید در جدول جداگانه و با provider، valid_from، valid_to، observed_at و evidence_ref نگهداری شوند. Alias هرگز کلید اصلی asset نیست.

### هویت توکن و شبکه
برای توکن قراردادی، حداقل chain namespace/chain_id و contract address لازم است. آدرس قرارداد بدون شبکه کافی نیست؛ یک رشته آدرس می‌تواند در شبکه‌های مختلف تکرار شود. checksum و canonicalization باید مطابق استاندارد همان زنجیره انجام شود. برای دارایی native که قرارداد ندارد، نوع هویت native-asset صریح باشد. wrapped asset، bridged asset و نسخه‌های رپ‌شده به‌صورت instanceهای جدا نگهداری و فقط با رابطه مستند به دارایی مرجع متصل شوند.

### Asset lineage و رویدادهای تغییر
رویدادها append-only و زمان‌مند ثبت شوند:
- REBRAND و TICKER_CHANGE
- TOKEN_MIGRATION و CONTRACT_REPLACEMENT
- FORK و TOKEN_SPLIT
- RE_DENOMINATION و redenomination ratio
- WRAP/UNWRAP و BRIDGE_RELATION
- VENUE_LISTING و VENUE_DELISTING
هر رویداد باید source_ref، event_time، published_at، ingested_at، available_at، valid_from، valid_to، verification_status و evidence payload داشته باشد. نسبت تبدیل یا تاریخ اثر بدون سند معتبر حدس زده نشود. داده‌های قرارداد قدیمی حذف یا به‌صورت بی‌قیدوشرط به قرارداد جدید منتقل نشوند.

### Venue و instrument mapping
ساختار پیشنهادی instrument:
venue_id، native_market_id، unified_symbol، base_asset_id، quote_asset_id، market_type، contract_type، expiry، settlement_asset، linear_or_inverse، multiplier، listing_time و delisting_time.
Spot، margin، dated future، perpetual swap و option ابزارهای متمایزند. قرارداد linear و inverse نیز از نظر واحد قیمت‌گذاری، وثیقه و PnL یکسان نیستند. market id را global فرض نکن؛ کلید آن حداقل با venue و بازار/محیط ترکیب شود. مشخصات تاریخی بازار را با snapshot زمان‌مند نگهداری کن، نه فقط metadata امروز.

### تعارض و وضعیت تصمیم
خروجی resolver:
IDENTITY_CONFIRMED، IDENTITY_PROBABLE، IDENTITY_CONFLICT، IDENTITY_UNKNOWN، LINEAGE_UNVERIFIED.
برای هر تطبیق، evidence vector مستقل نگهداری شود: شناسه provider، chain، contract، نام رسمی، اسناد مهاجرت، مشخصات بازار، منبع venue و زمان اعتبار. وزن ترکیبی دلخواه نساز؛ معیارهای پذیرش و آستانه‌های هر نوع evidence باید جداگانه مستند و با داده برچسب‌خورده ارزیابی شوند. در تعارض یا کمبود شواهد، abstain کن و ادغام نکن.

### لایه‌های داده پیشنهادی برای ممیزی
- genesis_asset_aliases: aliasها و بازه اعتبار.
- genesis_token_instances: chain و contract.
- genesis_instruments: ابزارهای معاملاتی و مشخصات قرارداد.
- genesis_venues: صرافی و محیط.
- genesis_asset_lineage: رویدادهای رابطه و مهاجرت.
- genesis_identity_evidence: شواهد، منبع، زمان و وضعیت.
این نام‌ها پیشنهاد طراحی‌اند؛ وجود یا نیاز واقعی آن‌ها در repository تأیید نشده است. پیش از هر تغییر باید schema و importer موجود ممیزی شوند و از ایجاد جدول تکراری خودداری شود.

### آزمون‌های پذیرش
1. دو پروژه با ticker یکسان هرگز صرفاً با ticker ادغام نشوند.
2. یک دارایی در دو venue بتواند asset_id مشترک ولی instrument_id متفاوت داشته باشد.
3. Spot و perpetual در ابزارهای جدا بمانند.
4. Linear و inverse قراردادهای مجزا با settlement و multiplier مشخص باشند.
5. token migration تاریخچه قرارداد قبلی را حفظ کند و نسبت تبدیل مستند داشته باشد.
6. fork، wrapped و bridged assets به‌اشتباه یکی نشوند.
7. delisted instrument و asset در داده تاریخی باقی بمانند.
8. هر alias و lineage event دارای زمان اعتبار و provenance باشد.
9. point-in-time replay نتواند از identity mapping منتشرشده پس از decision_time استفاده کند.
10. تعارض‌ها به IDENTITY_CONFLICT/UNKNOWN منتهی شوند، نه انتخاب خاموش یکی از منابع.

### محدودیت فعلی پروژه
وجود identity resolver کامل یا نگاشت همه venueها در کد فعلی تأیید نشده است. دیتابیس ۱۹ نمادی گزارش‌شده برای پوشش تاریخی Top100 کافی نیست. این درس هیچ داده‌ای دانلود نکرده و هیچ کدی را تغییر نداده است. load_examples و عضویت تاریخی Top100 همچنان نیازمند ممیزی/اصلاح جداگانه‌اند.

### منابع پژوهشی و فنی درس ۵۶
- CCXT Manual, Market Structure, Symbols and Market IDs; market IDs are exchange-specific and market types are distinct: https://docs.ccxt.com/docs/manual
- CCXT GitHub Manual, exchange market structure and market identifiers: https://github.com/ccxt/ccxt/wiki/Manual
- CoinMarketCap API Standards and Conventions, preferred cryptocurrency identifier and alternative symbol/slug lookup: https://coinmarketcap.com/api/documentation/guides/standards-and-conventions/
- CoinMarketCap API schemas, cryptocurrency map identity fields: https://coinmarketcap.com/api/documentation/pro-api-reference/~schemas

### وضعیت پس از درس ۵۶
- آموزش مفهومی: تکمیل شد.
- identity resolver و asset lineage در کد: انجام/تأیید نشده.
- cross-exchange venue/instrument mapping: انجام/تأیید نشده.
- مهاجرت‌ها، forkها و delisted lineage: پوشش کامل انجام/تأیید نشده.
- point-in-time identity replay و تست تعارض: انجام/تأیید نشده.
- نسخه V23.0.334 ثابت؛ SHADOW_ONLY؛ سفارش واقعی ممنوع.
- اتصال Radar و وزن ۳۵٪: تا عبور از تمام gateهای داده، آموزش و اعتبارسنجی ممنوع.
- درس بعدی: NEWS_AND_EVENT_DATA_POINT_IN_TIME_INTEGRITY.


## ۲۳) درس ۵۷ — NEWS_AND_EVENT_DATA_POINT_IN_TIME_INTEGRITY
تاریخ ثبت: ۲۰۲۶-۱۱-۲۸
وضعیت: آموزش مفهومی تکمیل شد؛ اتصال منابع خبری، ساخت Event Resolver، ذخیره‌سازی نسخه‌ها و آزمون point-in-time در پروژه انجام/تأیید نشده است.

### هدف و مرزبندی
ساخت خط لوله خبری/رویدادی که در بازپخش تاریخی فقط اطلاعاتی را ارائه کند که در زمان تصمیم واقعاً در دسترس بوده‌اند. تفکیک خبر، سند، اشاره به رویداد و خود رویداد؛ حفظ نسخه‌های اولیه و اصلاحی؛ جلوگیری از look-ahead، duplicate inflation و false confirmation. نسخه V23.0.334 ثابت؛ SHADOW_ONLY؛ مدل پایه ۱۳ ویژگی دست‌نخورده؛ مدل‌های Extended مستقل؛ سفارش واقعی ممنوع.

### زمان‌های مستقل
- event_time: زمان وقوع ادعایی یا اثبات‌شده رویداد.
- published_at: زمان انتشار ادعایی ناشر.
- first_seen_at: نخستین مشاهده قابل اثبات توسط منبع/سامانه.
- ingested_at: زمان دریافت خام توسط pipeline.
- available_at: اولین زمان قابل استفاده بودن رکورد پس از پردازش و کنترل.
- revised_at: زمان مشاهده نسخه اصلاحی.
- retracted_at: زمان مشاهده تکذیب/پس‌گرفتن خبر.
- effective_time/valid_time: بازه‌ای که واقعیت/اطلاعات از نظر دامنه معتبر است.
قانون: رکورد فقط وقتی برای decision_time مجاز است که available_at <= decision_time باشد. زمان ادعایی ناشر را به‌جای first_seen_at یا available_at قرار نده. timezone، daylight-saving، clock skew و دقت timestamp ثبت و کنترل شوند.

### سند، خبر و رویداد
یک اتفاق می‌تواند چندین سند و یک سند می‌تواند چند رویداد را پوشش دهد. موجودیت‌های منطقی:
- story_id: سند یا نسخه مشخص خبر.
- event_id: رویداد واقعی/ادعایی.
- event_mention_id: رابطه سند و رویداد.
- source_id: ناشر یا منبع اولیه.
- entity_id: دارایی، venue، سازمان یا شخص مرتبط.
بازنشر یک خبر سند جدید است اما لزوماً منبع مستقل یا رویداد جدید نیست. خبر تازه درباره همان اتفاق ممکن است اطلاعات جدیدی داشته باشد؛ دو رویداد مرتبط نیز نباید بی‌دلیل یکی شوند.

### نسخه‌ها، اصلاح و تکذیب
هر نسخه سند immutable نگهداری شود؛ نسخه جدید با parent_story_id یا revision chain به قبلی وصل شود. متن اولیه overwrite نشود. اختلاف نسخه‌ها، زمان دریافت، نوع تغییر و منبع حفظ شود. نسخه اصلاحی آینده در بازپخش گذشته قابل مشاهده نیست. تکذیب، وضعیت سند/رویداد را به‌روزرسانی می‌کند اما شواهد قبلی را حذف نمی‌کند. مدل event-based revision لازم است تا واکنش بازار به نسخه اولیه و اصلاح بعدی جداگانه قابل مطالعه باشد.

### Deduplication و استقلال منبع
چهار وضعیت باید از هم جدا شوند:
1. DUPLICATE_DOCUMENT: دریافت دوباره همان سند.
2. SYNDICATED_OR_REPUBLISHED: بازنشر یا انتشار هم‌محتوا توسط چند ناشر.
3. SAME_EVENT_NEW_INFORMATION: خبر جدید درباره همان رویداد.
4. RELATED_DISTINCT_EVENT: رویداد مرتبط اما مستقل.
شباهت متن به‌تنهایی کافی نیست. canonical URL، publisher, wire/source attribution، story identifiers، timestamp، entity links و تفاوت محتوایی به‌کار روند. چند ناشر که همگی یک خبرگزاری را نقل می‌کنند تأیید مستقل محسوب نمی‌شوند.

### وضعیت شواهد
UNVERIFIED، REPORTED، CORROBORATED، OFFICIALLY_CONFIRMED، DISPUTED، RETRACTED. وضعیت خبر از وضعیت حقیقت رویداد جدا باشد. تعداد منابع مستقل، نوع منبع، سابقه اصلاح، زمان مشاهده، ارتباط مستقیم/غیرمستقیم و تعارض روایت‌ها به‌صورت evidence vector نگهداری شود. خبر رسمی هم مصون از اصلاح نیست؛ تأیید رسمی باید به سند و زمان مشخص متصل باشد.

### معماری pipeline پیشنهادی
1. Raw immutable news archive.
2. Source registry و source policy/version.
3. Timestamp normalization و clock-quality checks.
4. Story/version resolver.
5. Entity resolver و point-in-time identity mapping.
6. Event extraction و event registry.
7. Duplicate/syndication detection.
8. Evidence/revision/dispute tracking.
9. Availability gate بر اساس decision_time.
10. Point-in-time feature snapshots و audit.
این معماری پیشنهادی است؛ وجود اجزای آن در V23.0.334 تأیید نشده است.

### منابع و محدودیت‌ها
- GDELT 2.0 Event Database و GKG داده‌های گسترده و چندزبانه دارند؛ مستندات پروژه به‌روزرسانی‌های ۱۵ دقیقه‌ای را توصیف می‌کند. تناوب feed به معنی پوشش کامل یا دسترسی فوری همه رویدادها نیست. https://gdeltproject.org/data.html
- GDELT توضیح می‌دهد که برای محتوای ingestشده، زمان شروع و پایان retrieval را نگه می‌دارد و برای منابع بیرونی می‌تواند زمان ایجاد ادعایی و زمان دریافت را جدا کند؛ برای برخی منابع وب، زمان retrieval ممکن است timestamp قابل اتکاتری از زمان ادعایی ناشر باشد. https://blog.gdeltproject.org/a-behind-the-scenes-look-at-how-we-think-about-master-file-formats-and-timestamping/
- SEC می‌گوید بسیاری از filingها ۱ تا ۳ دقیقه پس از EDGAR acceptance روی sec.gov در دسترس می‌شوند و timestamp مستقلی برای اولین لحظه availability محتوای هر filing ارائه نمی‌شود؛ پس acceptance_time را بدون بررسی availability به‌جای available_at نگذار. https://www.sec.gov/about/webmaster-frequently-asked-questions
- RavenPack توضیح می‌دهد که اصلاح خبر می‌تواند به‌صورت رویداد اطلاعاتی جداگانه مدل شود و timestamp آن می‌تواند زمان دریافت سند توسط سرور باشد؛ داده‌های provider و commercial licensing باید مستقل بررسی شوند. https://www.ravenpack.com/technology/news-aggregation
- نمونه مستندات داده RavenPack در پرونده SEC شامل timestamp دریافت UTC، شناسه story و شناسه پایدار entity است؛ این نمونه مشخصات provider را نشان می‌دهد، نه دسترسی رایگان به داده را. https://www.sec.gov/Archives/edgar/data/19617/000121390023029575/ea152745_424b2.htm

### خروجی پیشنهادی برای مغزهای دیگر
event_type، affected_entities، event_status، first_public_time، first_seen_at، available_at، source_independence، novelty، revision_status، evidence_refs و uncertainty_state. خروجی صرفاً شواهد است؛ sentiment مثبت/منفی مستقیماً دستور خرید/فروش نیست. در فقدان زمان معتبر یا شواهد کافی UNKNOWN/INSUFFICIENT_DATA حفظ شود.

### آزمون‌های پذیرش
1. خبر با available_at بعد از decision_time در replay دیده نشود.
2. نسخه اصلاحی آینده به گذشته نشت نکند.
3. بازنشرها منبع مستقل شمرده نشوند.
4. تکذیب، نسخه اولیه را حذف نکند.
5. event_time و published_at و first_seen_at و ingested_at تفکیک شوند.
6. timezone، DST و clock skew آزمون شوند.
7. سند چندرویدادی به همه event_idهای معتبر وصل شود.
8. خبر فاقد timestamp قابل اتکا UNKNOWN بماند.
9. تأخیر دریافت و پردازش برای هر source جداگانه اندازه‌گیری شود.
10. سوگیری زبانی/جغرافیایی و پوشش منبع گزارش شود.
11. missing data با neutral یا negative جایگزین نشود.
12. replay با raw records و revision chain قابل بازتولید باشد.
معیارهای ارزیابی مستقل: event precision/recall، entity-linking precision/recall، duplicate-resolution error، source-independence error، availability-lag distribution، timestamp validity و leakage rate. امتیاز ترکیبی دلخواه ساخته نشود.

### محدودیت فعلی پروژه
در این درس منبع خبری به پروژه متصل نشده، داده‌ای دانلود نشده، آرشیو خبر ساخته نشده و کدی تغییر نکرده است. پیاده‌سازی Event Resolver، Entity Resolver و point-in-time replay انجام/تأیید نشده است. نسخه V23.0.334 ثابت و SHADOW_ONLY باقی می‌ماند.

### وضعیت پس از درس ۵۷
- آموزش مفهومی: تکمیل شد.
- اتصال GDELT/SEC/ناشران به pipeline: انجام/تأیید نشده.
- raw news archive و revision history: انجام/تأیید نشده.
- Event Resolver و Entity Resolver: انجام/تأیید نشده.
- point-in-time replay و leakage tests: انجام/تأیید نشده.
- نسخه V23.0.334 ثابت؛ SHADOW_ONLY؛ سفارش واقعی ممنوع.
- اتصال Radar و وزن ۳۵٪: تا عبور از تمام gateهای داده، آموزش و اعتبارسنجی ممنوع.
- درس بعدی: ON_CHAIN_DATA_PROVENANCE_AND_POINT_IN_TIME_METRICS.


## ۲۴) درس ۵۸ — ON_CHAIN_DATA_PROVENANCE_AND_POINT_IN_TIME_METRICS
تاریخ ثبت: ۲۰۲۶-۱۱-۲۸
وضعیت: آموزش مفهومی تکمیل شد؛ اتصال node/provider، ساخت آرشیو زنجیره، محاسبه معیارهای on-chain و آزمون point-in-time در پروژه انجام/تأیید نشده است.

### هدف و مرزبندی
تعریف pipeline داده زنجیره‌ای با provenance، finality/reorg awareness و نسخه‌های تاریخی معیارها؛ جلوگیری از look-ahead ناشی از داده‌های دیررس، اصلاح‌شده یا برچسب‌های آدرس که بعداً کشف شده‌اند. نسخه V23.0.334 ثابت؛ SHADOW_ONLY؛ مدل پایه ۱۳ ویژگی دست‌نخورده؛ مدل‌های Extended مستقل؛ سفارش واقعی ممنوع.

### سه لایه داده
1. Raw blockchain data: block، header، parent hash، transaction، receipt، log و state.
2. Decoded observations: تفسیر رویداد قرارداد، انتقال توکن، آدرس‌ها و تعاملات.
3. Derived metrics: Exchange Netflow، Active Addresses، Realized Cap، MVRV، SOPR و Supply in Profit/Loss.
درستی لایه خام تضمین‌کننده درستی تفسیر یا برچسب‌گذاری نیست. خطای entity labeling می‌تواند metric را حتی با تراکنش خام صحیح آلوده کند.

### زمان‌های مستقل
block_timestamp، block_observed_at، block_finalized_at، provider_ingested_at، metric_computed_at، metric_available_at و metric_revised_at جداگانه ذخیره شوند. فقط داده‌ای که metric_available_at <= decision_time داشته باشد در بازپخش مجاز است. زمان بلاک، زمان مشاهده توسط node و زمان availability در سامانه یکسان فرض نشوند.

### Finality و reorganization
در Ethereum JSON-RPC، latest، safe و finalized معانی متفاوت دارند. latest آخرین head پیشنهادی است؛ safe و finalized وضعیت‌های قوی‌تری را نشان می‌دهند. سیاست پذیرش بلاک باید chain-specific و versioned باشد. وضعیت‌های پیشنهادی: OBSERVED، CONFIRMING، SAFE، FINALIZED، REORGED و UNKNOWN. بلاک خارج‌شده از canonical chain حذف نشود؛ reorg event ثبت و canonical status با تاریخچه تغییر یابد. تعداد confirmation و زمان finality بین شبکه‌ها قابل تعمیم نیست.

### Address intelligence و point-in-time labels
برچسب آدرس باید شامل chain namespace، address، entity_id، label_type، valid_from، valid_to، first_public_at، first_seen_by_system_at، available_at، source_ref، confidence_state و revision_id باشد. زمان شروع مالکیت/استفاده از آدرس با زمان کشف و انتشار برچسب یکسان نیست. برچسبی که در آینده کشف شده نباید در replay گذشته استفاده شود. برچسب‌های ارائه‌دهنده نیز حقیقت قطعی تلقی نشوند و اصلاحات آن‌ها نسخه‌بندی شوند.

### معیارها و محدودیت تفسیر
- Exchange Netflow: به کیفیت برچسب آدرس و تفکیک انتقال داخلی حساس است.
- Active Addresses: آدرس مساوی کاربر نیست؛ چندآدرسی و ربات‌ها تفسیر را محدود می‌کنند.
- Realized Cap: به روش قیمت‌گذاری آخرین جابه‌جایی و انتقال‌های غیرمعاملاتی حساس است.
- MVRV: به Realized Cap و تعریف عرضه وابسته است.
- SOPR: تعریف دقیق UTXO و روش محاسبه هزینه مبنا لازم دارد.
- Supply in Profit/Loss: به قیمت‌گذاری تاریخی، عرضه و روش provider وابسته است.
این معیارها به‌تنهایی ورود/خروج سرمایه واقعی را اثبات نمی‌کنند. custody movement، self-transfer، bridge، wrapped assets و exchange internal transfers می‌توانند برداشت غلط ایجاد کنند.

### معماری pipeline پیشنهادی
Blockchain node/RPC/public archive → immutable raw archive → canonical-chain/finality resolver → address/entity intelligence → decoded on-chain events → point-in-time metrics store → evidence registry. Raw payload، block hash، parent hash، tx hash، log index، chain ID، provider، retrieval time، decoder/ABI version و transformation version نگهداری شوند. داده قابل بازتولید و قابل ممیزی باشد.

### ساختارهای داده پیشنهادی برای ممیزی
genesis_chain_blocks، genesis_chain_observations، genesis_chain_reorg_events، genesis_address_labels، genesis_address_label_revisions، genesis_onchain_events، genesis_metric_definitions، genesis_metric_observations، genesis_metric_revisions و genesis_onchain_source_audit. این نام‌ها پیشنهاد هستند؛ وجود آن‌ها در repository تأیید نشده و قبل از تغییر باید schema فعلی بررسی شود.

### منابع و محدودیت‌های دسترسی
- Ethereum JSON-RPC documentation: block tags latest، safe و finalized و روش خواندن داده از node. https://ethereum.org/developers/docs/apis/json-rpc/
- Glassnode Research (15 Mar 2023), Introducing Point-in-Time Data: Addressing the Mutability of On-chain Metrics؛ درباره مسیر دسترسی داده و تغییرپذیری metricها و اهمیت point-in-time برای backtesting. https://research.glassnode.com/introducing-point-in-time-data/
- Google Cloud BigQuery Public Datasets documentation: برنامه public datasets؛ یک ترابایت پردازش در ماه می‌تواند رایگان باشد، اما queryهای مازاد، location و الزامات پروژه باید بررسی شوند. https://docs.cloud.google.com/bigquery/public-data
- OWASP Smart Contract Security Handbook, Evidence Collection and Preservation: raw response، trace، decoded logs، ABI و block hash را به‌عنوان شواهد قابل نگهداری توصیه می‌کند؛ node pruning و provider availability نیز باید در نظر گرفته شود. https://scs.owasp.org/handbooks/04-evm-forensics-defi-recovery/part2/evidence-collection-and-preservation/
دسترسی به RPC archive، historical state و داده provider ممکن است rate-limited یا پولی باشد. public dataset نیز به معنی SLA، کامل‌بودن یا رایگان‌بودن همه queryها نیست. در این درس هیچ داده‌ای دانلود یا به پروژه متصل نشده است.

### آزمون‌های پذیرش
1. reorged block از تاریخچه حذف نشود و تغییر canonical status ثبت شود.
2. معیار فقط از بلاک‌های پذیرفته‌شده طبق سیاست chain استفاده کند.
3. برچسب آدرس کشف‌شده در آینده در replay گذشته قابل استفاده نباشد.
4. metric revision به گذشته نشت نکند.
5. انتقال داخلی صرافی با ورود سرمایه جدید یکی فرض نشود.
6. bridge/wrapped/cross-chain movement دوباره‌شماری نشود.
7. failed transaction از successful transaction تفکیک شود.
8. ABI و contract version در طول زمان ثبت شوند.
9. coverage و ingestion/finality lag برای هر chain گزارش شود.
10. metric definition و نسخه کد محاسبه قابل بازتولید باشد.
11. داده ناقص صفر یا neutral فرض نشود.
12. point-in-time replay و leakage tests اجرا شوند.
معیارهای مستقل: chain coverage، block lag، finality lag، reorg frequency، label revision rate، metric revision magnitude، address-label precision/recall، availability lag و replay leakage. امتیاز ترکیبی دلخواه ساخته نشود.

### محدودیت فعلی پروژه
اتصال node/provider، آرشیو خام زنجیره، reorg resolver، address intelligence و metric store در V23.0.334 انجام/تأیید نشده است. داده ۱۹ نمادی موجود، پوشش On-chain market-wide یا Top100 تاریخی را ثابت نمی‌کند. هیچ کدی در این درس تغییر نکرده است.

### وضعیت پس از درس ۵۸
- آموزش مفهومی: تکمیل شد.
- اتصال node/provider: انجام/تأیید نشده.
- آرشیو خام بلاک و reorg history: انجام/تأیید نشده.
- address labels با زمان اعتبار و revision: انجام/تأیید نشده.
- point-in-time on-chain metrics: انجام/تأیید نشده.
- replay و leakage tests: انجام/تأیید نشده.
- نسخه V23.0.334 ثابت؛ SHADOW_ONLY؛ سفارش واقعی ممنوع.
- مدل پایه ۱۳ ویژگی دست‌نخورده؛ مدل Extended مستقل.
- اتصال Radar و وزن ۳۵٪ تا عبور از تمام gateها ممنوع.
- درس بعدی: DERIVATIVES_MARKET_DATA_PROVENANCE_AND_FUNDING_OPEN_INTEREST_LIQUIDATIONS.


## ۲۵) درس ۵۹ — DERIVATIVES_MARKET_DATA_PROVENANCE_AND_FUNDING_OPEN_INTEREST_LIQUIDATIONS
تاریخ ثبت: ۲۰۲۶-۱۱-۲۸
وضعیت: آموزش مفهومی تکمیل شد؛ اتصال provider، جمع‌آوری تاریخچه کامل مشتقات، ساخت normalizer و آزمون تاریخی در پروژه انجام/تأیید نشده است.

### هدف و مرزبندی
تعریف لایه مستقل داده مشتقات برای Funding، Open Interest، Mark/Index Price، Basis، Liquidations و ADL؛ حفظ venue و instrument identity و جلوگیری از تفسیر اشتباه OI به‌عنوان ورود سرمایه یا liquidation feed به‌عنوان پوشش کامل بازار. نسخه V23.0.334 ثابت؛ SHADOW_ONLY؛ مدل پایه ۱۳ ویژگی دست‌نخورده؛ مدل‌های Extended مستقل؛ سفارش واقعی ممنوع.

### چهار خانواده داده
- Funding: نرخ پرداخت دوره‌ای و پرداخت/دریافت بین طرف‌های قرارداد طبق قواعد venue.
- Open Interest: تعداد یا ارزش قراردادهای باز و تسویه‌نشده؛ با حجم معاملات یکسان نیست.
- Liquidation: سفارش/اجرای اجباری مشاهده‌شده طبق feed و قواعد venue؛ داده عمومی ممکن است ناقص باشد.
- Basis: اختلاف قیمت قرارداد مشتقه با قیمت مرجع Spot/Index، با تعریف و timestamp مشخص.
Long و Short در هر قرارداد باز دو سوی یک تعهدند؛ OI جهت خالص بازار را به‌تنهایی نشان نمی‌دهد.

### Funding
Funding مثبت معمولاً پرداخت Long به Short و Funding منفی معمولاً پرداخت Short به Long را نشان می‌دهد، اما قواعد قرارداد، فرمول، cap/floor، funding interval و special rates باید برای هر venue/instrument جداگانه نسخه‌بندی شوند. Funding بالا به‌تنهایی سیگنال reversal یا short نیست. Funding history باید fundingTime، rate، associated mark price، rateType، interval و مشخصات قرارداد را نگهداری کند. نرخ پیش‌بینی‌شده از نرخ نهایی پرداخت‌شده جدا باشد.

### Open Interest
Volume مجموع معاملات در بازه است؛ OI قراردادهای باز باقی‌مانده است. افزایش OI به‌تنهایی به معنی ورود پول نقد جدید، افزایش Longها یا افزایش جهت‌دار تقاضا نیست؛ هر قرارداد باز یک طرف Long و یک طرف Short دارد. OI بر حسب contract count، base quantity و notional value جدا نگهداری شود. واحد و multiplier قرارداد، quote/settlement asset و روش ارزش‌گذاری باید مشخص باشد.
ماتریس Price × OI فقط فرضیه تولید می‌کند:
- Price up + OI up: مشارکت/تعهدات باز بیشتر؛ جهت برنده معلوم نیست.
- Price up + OI down: احتمال short covering یا بسته‌شدن موقعیت‌ها.
- Price down + OI up: افزایش موقعیت‌های باز در افت؛ جهت پوزیشن‌ها نامعلوم.
- Price down + OI down: احتمال کاهش اهرم یا بسته‌شدن Longها.
Funding، Spot volume، basis، liquidation و market regime برای تفسیر لازم‌اند؛ هیچ حالت به‌تنهایی برچسب قطعی ندارد.

### Liquidation و ADL
Liquidation با قواعد maintenance margin و mark/reference price مرتبط است. Last Price به‌تنهایی معیار قطعی trigger نیست. ADL از liquidation عادی جدا باشد. feed حساب کاربر با public market stream یکسان نیست؛ یک public stream یا نمونه‌های انتخابی venue را به کل بازار تعمیم نده. liquidation quantity معادل زیان نهایی معامله‌گر نیست. رویدادهای مشاهده‌شده باید venue، instrument، side، order type، execution type، quantity، price، event time و source داشته باشند. نبود رویداد در feed اثبات نبود liquidation نیست.

### Mark, Index و Last Price
- last_price: آخرین معامله ثبت‌شده.
- mark_price: قیمت مرجع محاسباتی برای risk/margin طبق قواعد venue.
- index_price: شاخص حاصل از بازارهای مرجع.
منبع index constituents، فرمول mark، basis، update interval و نسخه قواعد باید ثبت شوند. قیمت‌ها جایگزین یکدیگر نیستند.

### هویت ابزار و واحدها
هر مشاهده به venue_id و instrument_id متصل باشد و market_type، contract_type، settlement_asset، quote، linear_or_inverse، multiplier، expiry، quanto/contract specifications و version زمان‌مند داشته باشد. قراردادهای USD-M و COIN-M، perpetual و dated futures، linear و inverse کورکورانه ادغام نشوند. OI contracts و OI notional جدا بمانند و تبدیل inverse با multiplier و مشخصات قرارداد انجام شود.

### Timestamp و provenance
برای هر observation، event_time، exchange_time، published_at، ingested_at و available_at ثبت شود. فقط available_at <= decision_time در replay مجاز است. REST snapshot و WebSocket event جدا باشند؛ sequence/update IDs، reconnect gaps، duplicate events، late arrivals و provider revisions audit شوند. منبع، endpoint/stream، payload hash، schema version، retrieval status و transformation version نگهداری شود.

### محدودیت منابع و پوشش
- Binance USDⓈ-M REST documentation: funding rate history شامل fundingTime، fundingRate و markPrice مرتبط است و با startTime/endTime و pagination قابل دریافت است. https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/market-data
- Binance USDⓈ-M Open Interest documentation: current OI و historical OI endpoints جدا هستند؛ مستندات endpoint تاریخی محدودیت پنجره داده را به آخرین یک ماه اعلام می‌کند و بازه‌های بدون معامله ممکن است رکورد نداشته باشند. https://developers.binance.info/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/market-data
- Binance WebSocket Market Streams: اتصال ۲۴ ساعته، ping/pong و محدودیت تعداد پیام/stream دارد؛ قطع اتصال و recovery باید مدیریت شود. https://developers.binance.com/en/docs/products/derivatives-trading-coin-futures/websocket-market-streams/Connect
- Binance user data streams: eventهای account/order شامل execution type و وضعیت‌های مرتبط با liquidation/ADL هستند؛ این داده خصوصی حساب است و معادل پوشش عمومی بازار نیست. https://developers.binance.com/en/docs/products/derivatives-trading-coin-futures/user-data-streams
- CME Group Open Interest explainer و CFTC explanatory notes: OI قراردادهای باز و offset نشده است و با volume تفاوت دارد. https://www.cmegroup.com/education/courses/introduction-to-futures/open-interest ; https://www.cftc.gov/MarketReports/CommitmentsofTraders/ExplanatoryNotes/index.htm
Historical OI، liquidation archives و long/short account ratios ممکن است محدود به پنجره کوتاه، provider، venue یا پلن باشند. در این درس داده‌ای دانلود یا به پروژه متصل نشده است.

### معماری پیشنهادی
Raw derivatives archive → instrument/venue resolver → funding store → OI store → mark/index/basis store → liquidation/ADL event store → point-in-time normalizer → independent evidence registry. این معماری پیشنهادی است؛ وجود آن در V23.0.334 تأیید نشده است.

### آزمون‌های پذیرش
1. Funding paid و predicted funding جدا باشند.
2. تغییر funding interval، cap/floor و special rate ثبت شود.
3. OI contracts از OI notional جدا باشد.
4. linear و inverse فقط با تبدیل مستند مقایسه شوند.
5. OI هر venue قابل ردیابی و جداگانه گزارش شود.
6. OI increase به ورود سرمایه یا جهت Long تعبیر نشود.
7. liquidation feed ناقص به کل بازار تعمیم داده نشود.
8. liquidation از ADL و forced order از trade عادی جدا باشد.
9. mark price از last و index price جدا باشد.
10. event time و available_at در replay کنترل شوند.
11. WebSocket disconnect/reconnect و sequence gaps آشکار شوند.
12. missing observations به صفر تبدیل نشوند.
معیارهای مستقل: funding coverage/lag/revision، OI coverage by venue and contract, OI unit consistency، basis error، liquidation feed coverage، reconnect gap duration، timestamp validity و replay leakage. امتیاز ترکیبی دلخواه ساخته نشود.

### خروجی پیشنهادی
FUNDING_EXTREME، FUNDING_REGIME_SHIFT، OI_EXPANSION، OI_CONTRACTION، PRICE_OI_DIVERGENCE، BASIS_DISLOCATION، OBSERVED_LIQUIDATION_CLUSTER، POSSIBLE_LEVERAGE_STRESS، DERIVATIVES_DATA_INCOMPLETE و UNKNOWN. این‌ها شواهد توصیفی‌اند، نه دستور معامله. coverage و uncertainty باید همراه خروجی باشند.

### محدودیت فعلی پروژه
اتصال مشتقات، آرشیو تاریخی OI/liquidations، cross-venue normalization و replay در پروژه انجام/تأیید نشده‌اند. دیتابیس ۱۹ نمادی موجود، پوشش کامل مشتقات بازار را ثابت نمی‌کند. هیچ کدی در این درس تغییر نکرده است.

### وضعیت پس از درس ۵۹
- آموزش مفهومی: تکمیل شد.
- funding/OI/mark/index/basis pipeline: انجام/تأیید نشده.
- liquidation و ADL archive: انجام/تأیید نشده.
- cross-venue contract normalization: انجام/تأیید نشده.
- point-in-time replay و leakage tests: انجام/تأیید نشده.
- نسخه V23.0.334 ثابت؛ SHADOW_ONLY؛ سفارش واقعی ممنوع.
- مدل پایه ۱۳ ویژگی دست‌نخورده؛ مدل Extended مستقل.
- اتصال Radar و وزن ۳۵٪ تا عبور از تمام gateها ممنوع.
- درس بعدی: ORDER_BOOK_AND_TRADE_MICROSTRUCTURE_DATA_PROVENANCE.


## ۲۶) درس ۶۰ — ORDER_BOOK_AND_TRADE_MICROSTRUCTURE_DATA_PROVENANCE
تاریخ ثبت: ۲۰۲۶-۱۱-۲۸
وضعیت: آموزش مفهومی تکمیل شد؛ پیاده‌سازی collector، order-book reconstruction، microstructure feature pipeline و replay tests در پروژه انجام/تأیید نشده است.

### هدف و مرزبندی
ساخت چارچوب داده‌ای برای L1/L2/L3، trades، order-flow، عمق، اسپرد، لغزش و نقدینگی؛ بدون اشتباه‌گرفتن سفارش ثبت‌شده با معامله اجراشده یا تعمیم دفتر یک venue به کل بازار. نسخه V23.0.334 ثابت؛ SHADOW_ONLY؛ مدل پایه ۱۳ ویژگی دست‌نخورده؛ مدل Extended مستقل؛ سفارش واقعی ممنوع.

### خانواده‌های داده
- L1 / Best Bid-Ask: بهترین Bid و Ask و مقدار آن‌ها؛ برای spread و وضعیت top-of-book.
- L2 / Market by Price: مقدار تجمیعی هر سطح قیمت؛ queue position و هویت تک‌تک سفارش‌ها را کامل نمی‌دهد.
- L3 / Market by Order: جزئیات سفارش‌های منفرد و اطلاعات صف، در صورت ارائه venue.
- Trades / Matches: معاملات اجراشده؛ با سفارش‌های باز یا لغوشده یکی نیست.
CME توضیح می‌دهد MBO اطلاعات سفارش منفرد و queue position را فراهم می‌کند، درحالی‌که MBP مقادیر را در سطح قیمت تجمیع می‌کند و بازسازی دقیق جایگاه صف را ممکن نمی‌کند.

### Snapshot و incremental order book
دفتر محلی باید با Snapshot اولیه و جریان incremental updates ساخته شود:
1. WebSocket را باز و رویدادها را buffer کن.
2. REST depth snapshot و آخرین update ID را دریافت کن.
3. رویدادهای قدیمی‌تر از snapshot را کنار بگذار.
4. نخستین رویداد باید از نظر update ID با snapshot همپوشانی معتبر داشته باشد.
5. هر event بعدی باید پیوستگی sequence را حفظ کند.
6. مقدار quantity جدید برای price level جایگزین مقدار قبلی شود؛ quantity صفر سطح را حذف کند.
7. اگر sequence gap تشخیص داده شد، دفتر محلی invalid شود و snapshot/resync از نو انجام شود.
Binance Spot WebSocket documentation جزئیات U/u و روش snapshot-buffer synchronization را مشخص می‌کند. Snapshot محدود به تعداد مشخصی level است و سطح‌های خارج از محدوده لزوماً شناخته‌شده نیستند. بنابراین partial depth را با full book اشتباه نکن.

### شاخص‌های پایه
- Spread = BestAsk - BestBid.
- Relative spread = Spread / MidPrice؛ MidPrice = (BestBid + BestAsk) / 2.
- Depth: مقدار Bid و Ask در محدوده قیمت/سطوح تعریف‌شده، جداگانه و با واحد مشخص.
- OBI = (BidDepth - AskDepth) / (BidDepth + AskDepth)، در پنجره و تعداد سطوح تعریف‌شده.
- Microprice = (AskPrice × BidQty + BidPrice × AskQty) / (BidQty + AskQty)، در شرایط معتبر بودن هر دو طرف.
OBI و Microprice توصیف عدم‌تعادل مشاهده‌شده‌اند، نه تضمین جهت آینده. پارامتر پنجره، تعداد level، normalization و واحد باید ثبت شود.

### Order Flow Imbalance
Snapshot تنها یک عکس لحظه‌ای است. OFI تغییرات Bid/Ask و رویدادهای limit order addition، cancellation و execution را در طول زمان تحلیل می‌کند. پژوهش Cont, Kukanov & Stoikov (2014) رابطه کوتاه‌مدت OFI با تغییر قیمت را گزارش می‌کند و شیب اثر را وابسته به عمق بازار می‌داند. این یافته تضمین علّیت یا تعمیم قطعی به همه venueها و دارایی‌ها نیست.
منبع: https://academic.oup.com/jfec/article/12/1/47/816163

### Order, cancellation, execution و spoofing
Limit addition، cancellation و trade execution باید event typeهای مستقل باشند. سفارش ثبت‌شده معامله نیست و ممکن است لغو شود. لغو سریع یا سفارش بزرگ به‌تنهایی spoofing را ثابت نمی‌کند. الگوهای تکرارشونده، زمان‌بندی، تغییر قیمت، execution، رفتار دو طرف و پوشش چند venue فقط می‌توانند شواهد مشکوک ایجاد کنند؛ خروجی حقوقی/قطعی تولید نشود. OHLCV یا L2 تجمیعی برای شناسایی قطعی سفارش‌دهنده یا قصد او کافی نیست.

### Trade aggressor semantics
Maker/Taker و aggressor side باید طبق تعریف همان API تفسیر شوند. Buyer/Seller field لزوماً aggressor را تعیین نمی‌کند مگر semantics صریح venue این رابطه را تعریف کرده باشد. Coinbase Exchange مستندات Level2 و Matches را به‌عنوان کانال‌های جداگانه عرضه می‌کند؛ یکی برای book updates و دیگری برای معاملات اجراشده. feedها و schema versions باید مستقل بمانند.

### Liquidity و market impact
Displayed depth با executed volume یا کل نقدینگی بازار برابر نیست. موارد زیر جداگانه اندازه‌گیری شوند:
- displayed depth و executed volume
- cancellation rate با تعریف روشن صورت/مخرج و پنجره
- resiliency: سرعت بازسازی depth پس از معامله یا شوک
- slippage نسبت به decision/arrival benchmark
- market impact و adverse selection
- spread، latency و fillability به‌عنوان ابعاد مستقل
Hidden/Iceberg orders، off-venue liquidity، محدودیت snapshot و venue coverage باید به‌عنوان محدودیت ثبت شوند.

### Provenance و timestamp
برای هر event/snapshot:
venue_id، instrument_id، market_type، source/feed/channel، schema_version، event_time، exchange_time، published_at، received_at، ingested_at، available_at، sequence/update IDs، payload hash، snapshot ID، retrieval status و collector version.
REST snapshot و WebSocket incremental event از هم تفکیک شوند. Reconnect، sequence gap، duplicate، late event، stale book، dropped messages و resync در audit log ثبت شوند. فقط داده‌ای که available_at آن از decision_time تجاوز نمی‌کند در replay مجاز است.

### منابع معتبر
- Binance Spot WebSocket Streams: diff depth، U/u update IDs، snapshot synchronization، حذف سطح با quantity صفر و محدودیت depth snapshot. https://github.com/binance/binance-spot-api-docs/blob/master/web-socket-streams.md
- Binance Spot WebSocket API docs: مشخصات stream و event schema. https://developers.binance.info/en/docs/catalog/core-trading-spot-trading/api/ws-streams
- Coinbase Exchange WebSocket feeds: Level2، Matches و Full channel و تفاوت کارکرد آنها. https://help.coinbase.com/en/developer-platform/websocket-feeds/exchange
- CME Group Market by Order FAQ: تفاوت MBO و MBP و queue/order-level visibility. https://www.cmegroup.com/articles/faqs/market-by-order-mbo.html
- Cont, Kukanov & Stoikov, The Price Impact of Order Book Events, Journal of Financial Econometrics (2014): empirical OFI and depth relationship. https://academic.oup.com/jfec/article/12/1/47/816163
- Binance API changelog: تغییرات نسخه‌ای depth endpointها؛ schema و محدودیت‌ها باید زمان‌مند نگهداری شوند. https://binance-docs.github.io/apidocs/spot/en/
مستندات API متغیرند؛ در پیاده‌سازی باید schema و changelog زمان استفاده pin و ثبت شود.

### معیارهای آزمون پذیرش
1. snapshot و stream با update ID همگام شوند.
2. sequence gap باعث invalidation و resync شود.
3. duplicate event دوباره اعمال نشود.
4. zero quantity سطح را حذف کند.
5. L2 تجمیعی به‌عنوان L3 معرفی نشود.
6. order addition/cancellation/execution مستقل باشند.
7. maker/taker با aggressor side بدون تعریف صریح یکی نشود.
8. partial snapshot به‌عنوان full depth معرفی نشود.
9. tick size، lot size، quantity units و contract specs رعایت شوند.
10. stale book، latency، packet loss و reconnect قابل مشاهده باشند.
11. venueها و spot/derivatives با هویت مستقل بمانند.
12. available_at و point-in-time replay leakage کنترل شوند.
13. OBI/OFI در چند پنجره و رژیم ارزیابی و پایداری آن‌ها بررسی شود.
14. market impact و slippage با داده اجرا/بازپخش معتبر سنجیده شود؛ داده مصنوعی به‌عنوان حقیقت بازار استفاده نشود.
معیارهای مستقل: book coverage، sequence continuity، resync frequency، event latency، stale duration، spread/depth accuracy، trade coverage، OFI stability، impact error و venue coverage. وزن ترکیبی دلخواه ساخته نشود.

### خروجی پیشنهادی
SPREAD_WIDENING، DEPTH_IMBALANCE، ORDER_FLOW_IMBALANCE، AGGRESSOR_BUY_PRESSURE، AGGRESSOR_SELL_PRESSURE، DEPTH_WITHDRAWAL، LIQUIDITY_REPLENISHMENT، POSSIBLE_ABSORPTION، POSSIBLE_ORDER_DECEPTION، MARKET_IMPACT_ELEVATED، ORDER_BOOK_STALE، SEQUENCE_GAP، MICROSTRUCTURE_DATA_INCOMPLETE و UNKNOWN. همه شواهد توصیفی و وابسته به venue/time window/coverage هستند؛ دستور معامله نیستند.

### محدودیت فعلی پروژه
وجود L1/L2/L3 archive، collector، local book reconstruction، OFI engine، trade aggressor normalizer و تاریخی چندساله در V23.0.334 انجام/تأیید نشده است. دیتابیس ۱۹ نمادی OHLCV موجود جایگزین این داده‌ها نیست. در این درس هیچ کدی در پروژه تغییر نکرده است.

### وضعیت پس از درس ۶۰
- آموزش مفهومی: تکمیل شد.
- L1/L2/L3 و trade archive: انجام/تأیید نشده.
- order book reconstruction و sequence recovery: انجام/تأیید نشده.
- OFI و microstructure feature pipeline: انجام/تأیید نشده.
- historical replay و leakage tests: انجام/تأیید نشده.
- نسخه V23.0.334 ثابت؛ SHADOW_ONLY؛ سفارش واقعی ممنوع.
- مدل پایه ۱۳ ویژگی دست‌نخورده؛ مدل Extended مستقل.
- اتصال Radar و وزن ۳۵٪ تا عبور از تمام gateها ممنوع.
- درس بعدی: EXECUTION_COST_AND_MARKET_IMPACT_MODEL_VALIDATION.


## ۲۷) درس ۶۱ — EXECUTION_COST_AND_MARKET_IMPACT_MODEL_VALIDATION
تاریخ ثبت: ۲۰۲۶-۱۱-۲۸
وضعیت: آموزش مفهومی تکمیل شد؛ پیاده‌سازی شبیه‌ساز، گردآوری داده اجرای واقعی، کالیبراسیون و آزمون خارج از نمونه در پروژه انجام/تأیید نشده است.

### هدف و مرزبندی
تعریف چارچوب مستقل برای هزینه اجرا، implementation shortfall، market impact، fill probability، partial/no fill، latency و اعتبارسنجی شبیه‌ساز. این درس مجوز اجرای سفارش نیست. نسخه V23.0.334 ثابت؛ SHADOW_ONLY؛ مدل پایه ۱۳ ویژگی دست‌نخورده؛ مدل Extended مستقل؛ سفارش واقعی و آزمایشی به صرافی ممنوع.

### قیمت‌های مرجع
- decision_price: قیمت قابل مشاهده در لحظه تصمیم.
- arrival_price: قیمت مرجع در زمان رسیدن فرضی سفارش به بازار.
- execution_price: قیمت اجرای واقعی یا شبیه‌سازی‌شده؛ نوع آن باید صریح باشد.
- exit_price: قیمت مرجع خروج.
زمان تصمیم، زمان ارسال فرضی، زمان ورود به venue و زمان fill باید timestampهای مستقل داشته باشند. قیمت سیگنال معادل قیمت اجرا نیست.

### اجزای هزینه
Exchange/trading fees، bid-ask spread، slippage، temporary/permanent market impact، funding، borrow cost، latency cost، opportunity cost، settlement/transfer costs و هزینه‌های شبکه در صورت کاربرد. هزینه‌ها باید جدا ثبت و از double counting جلوگیری شود. اگر execution VWAP از عبور سطوح book محاسبه شده و spread را دربر دارد، spread نباید دوباره به آن افزوده شود.
MiFID II best execution عوامل قیمت، هزینه، سرعت، احتمال اجرا و تسویه، اندازه و ماهیت سفارش را در نظر می‌گیرد.
منبع: https://eur-lex.europa.eu/legal-content/EN/TXT/?uri=CELEX:32014L0065

### Implementation Shortfall
برای خرید، صورت ساده‌شده:
IS = Q × (average_execution_price - decision_price) + explicit_costs.
برای فروش علامت جهت معامله معکوس می‌شود. در چند fill، قیمت متوسط باید با مقدار هر fill وزن‌دهی شود؛ partial/no fill و opportunity cost جداگانه گزارش شوند. IS تماماً market impact نیست؛ حرکت عمومی بازار بین تصمیم و اجرا نیز می‌تواند در آن اثر بگذارد. تفکیک price impact، delay cost و opportunity cost نیازمند benchmark و روش attribution روشن است.
منابع: CFA Institute Research Foundation, Transaction Cost Measurement and Management (2015): https://www.cfainstitute.org/sites/default/files/-/media/documents/book/rf-publication/2015/rf-v2015-n4-1-pdf.pdf ؛ Harris, Transaction Cost Analysis: https://pages.stern.nyu.edu/~jhasbrou/STPP/drafts/STPPms13b.pdf

### Market impact
Almgren–Chriss دو مؤلفه اصلی را جدا می‌کند:
- Temporary impact: اثر کوتاه‌مدت مصرف نقدینگی و عدم‌تعادل عرضه/تقاضا.
- Permanent impact: مؤلفه پایدارتر در قیمت مرجع.
همچنین هزینه مورد انتظار باید در برابر ریسک تغییر قیمت حین اجرا سنجیده شود؛ اجرای سریع‌تر می‌تواند impact را بالا ببرد و اجرای آهسته‌تر می‌تواند timing risk و opportunity cost را افزایش دهد. فرض‌های مدل (فرایند قیمت، شکل تابع impact، ریسک و نقدشوندگی) باید ثبت شوند؛ نتایج مدل تحلیلی بدون کالیبراسیون تجربی واقعیت بازار محسوب نمی‌شوند.
منبع: Almgren & Chriss, Optimal Execution of Portfolio Transactions (2000): https://www.smallake.kr/wp-content/uploads/2016/03/optliq.pdf

### مثال محاسبه order-book sweep
برای ask levels برابر (100.00,20)، (100.10,30)، (100.20,50)، سفارش خرید فرضی 60 واحد از سه سطح اول به‌ترتیب 20، 30 و 10 واحد می‌گیرد. VWAP = [20×100 + 30×100.10 + 10×100.20]/60 ≈ 100.0833. در مقایسه با benchmark برابر 100، لغزش حدود 0.0833 دلار در هر واحد است. این صرفاً snapshot sweep است و تغییرات دفتر تا رسیدن سفارش، صف، latency، احتمال fill، fees و impact ناشی از سفارش را کامل مدل نمی‌کند.

### سطوح شبیه‌سازی
1. OHLCV/bar-based: تخمین محدود؛ ترتیب معاملات، spread و صف واقعی در دسترس نیستند.
2. L1/L2 snapshot: عمق قابل مشاهده در یک لحظه؛ تغییرات میان snapshotها و صف دقیق کامل نیست.
3. Event-driven order-book replay: نیازمند eventهای مرتب، sequence معتبر، trades و reconstruction قابل اتکا.
سطح روش باید همراه هر نتیجه گزارش شود. نتیجه bar-based نباید به‌عنوان full order-book replay معرفی شود. داده مصنوعی صرفاً برای unit test الگوریتم است و شاهد بازار محسوب نمی‌شود.

### Fill و lifecycle سفارش فرضی
خروجی‌ها FULL_FILL، PARTIAL_FILL، NO_FILL، CANCELLED، EXPIRED و UNKNOWN جدا باشند. مدل باید quantity filled، remaining quantity، time-to-first-fill، completion time، queue assumptions، cancellation، price-through و market state را لحاظ کند. بدون داده صف یا event replay کافی، fill probability باید UNKNOWN/NOT_SIMULATED باشد؛ fill کامل فرض نشود.
SEC Rule 605 FAQs تفکیک partial execution/cancellation و زمان دریافت/اجرا را تشریح می‌کند: https://www.sec.gov/rules-regulations/staff-guidance/trading-markets-frequently-asked-questions/frequently-asked-questions-rule-605-regulation-nms
SEC Rule 606 FAQ نیز درباره محاسبه زمان سفارش‌های چند fill و لغو remainder راهنمایی دارد: https://www.sec.gov/rules-regulations/staff-guidance/trading-markets-frequently-asked-questions/faq-rule-606-regulation

### ورودی‌های بالقوه مدل هزینه
order size، size/volume participation، visible depth، spread، volatility، OFI، market regime، time-of-day، venue، instrument/contract type، order type، latency، fees، funding/borrow و historical execution conditions. هر ویژگی باید point-in-time باشد. اثرات linear/nonlinear، interaction و regime dependence باید روی داده خارج از نمونه سنجیده شوند؛ ضرایب حدسی پذیرفته نیستند.

### اعتبارسنجی
- MAE/RMSE برای خطای هزینه و قیمت اجرا.
- Bias برای کم‌برآورد یا بیش‌برآورد سیستماتیک.
- Fill-ratio error و fill-probability calibration.
- Completion-time error.
- Tail-cost error در بازارهای کم‌عمق/بحرانی.
- Coverage و نرخ NOT_SIMULATED/UNKNOWN.
گزارش باید به تفکیک venue، instrument، اندازه سفارش، order type، رژیم بازار، ساعت و سطح شبیه‌سازی باشد. میانگین کل می‌تواند خطای شدید زیرگروه را پنهان کند. benchmark و واحد basis points/quote/base باید مشخص باشند.

### جلوگیری از leakage
- snapshot و trades فقط تا available_at و زمان تصمیم مجازند.
- latency و processing delay لحاظ شوند.
- داده آینده، fill آینده و عمق پس از تصمیم وارد ویژگی‌های تصمیم نشوند.
- calibration و evaluation زمانی جدا باشند.
- walk-forward، purging و embargo اعمال شوند.
- market regimeهای بحران و liquidity stress جدا ارزیابی شوند.
- هر تغییر در venue fee schedule یا contract specification نسخه‌بندی شود.

### معماری پیشنهادی
Opportunity/decision timestamp → point-in-time L1/L2/trades/fees/funding/latency → spread/slippage/impact/fill/time models → shadow execution simulator → validation/error registry. این معماری پیشنهادی است؛ وجود یا اتصال آن در V23.0.334 تأیید نشده است.

### معیارهای پذیرش
1. همه اجزای هزینه جدا و بدون double counting باشند.
2. decision/arrival/execution/exit benchmarks مشخص باشند.
3. partial/no fill و opportunity cost حذف نشوند.
4. مدل با داده اجرای معتبر یا replay کالیبره شود.
5. سطح شبیه‌سازی و پوشش داده اعلام شود.
6. هزینه و fill error برای هر venue و regime گزارش شود.
7. بحران و بازار کم‌عمق جدا آزموده شوند.
8. leakage در point-in-time replay رد شود.
9. baseline ساده با challenger خارج از نمونه مقایسه شود.
10. خروجی ناکافی NOT_SIMULATED/UNKNOWN باشد.
11. تمام عملیات SHADOW_ONLY باقی بماند؛ هیچ سفارش واقعی یا آزمایشی ارسال نشود.

### محدودیت فعلی پروژه
وجود event-driven execution replay، داده کامل صف/اجرای venueها، calibrated impact/fill model و validation خارج از نمونه در پروژه انجام/تأیید نشده است. دیتابیس OHLCV فعلی به‌تنهایی برای اثبات fill یا هزینه اجرای واقعی کافی نیست. در این درس هیچ کدی در پروژه تغییر نکرده است.

### وضعیت پس از درس ۶۱
- آموزش مفهومی: تکمیل شد.
- execution cost ledger و benchmark timestamps: انجام/تأیید نشده.
- event-driven replay و fill model: انجام/تأیید نشده.
- market impact calibration: انجام/تأیید نشده.
- out-of-sample validation و regime stress tests: انجام/تأیید نشده.
- نسخه V23.0.334 ثابت؛ SHADOW_ONLY؛ سفارش واقعی ممنوع.
- مدل پایه ۱۳ ویژگی دست‌نخورده؛ مدل Extended مستقل.
- اتصال Radar و وزن ۳۵٪ تا عبور از تمام gateها ممنوع.
- درس بعدی: DATA_QUALITY_GOVERNANCE_AND_CROSS_BRAIN_ACCEPTANCE_TESTING.


## ۲۸) درس ۶۲ — DATA_QUALITY_GOVERNANCE_AND_CROSS_BRAIN_ACCEPTANCE_TESTING
تاریخ ثبت: ۲۰۲۶-۱۱-۲۸
وضعیت: آموزش مفهومی تکمیل شد؛ Brain Contract نهایی در کد، تست‌های جامع و پذیرش واقعی همه مغزها در پروژه انجام/تأیید نشده است.

### هدف و مرزبندی
تعریف چارچوب حاکمیت داده، قرارداد استاندارد مغزها، آزمون کیفیت، آزمون مستقل هر مغز، آزمون Cross-Brain و Gateهای پذیرش. پایان این درس به معنی اجرای تست‌ها یا پذیرش سامانه نیست. نسخه V23.0.334 ثابت؛ SHADOW_ONLY؛ مدل پایه ۱۳ ویژگی دست‌نخورده؛ مدل Extended مستقل؛ سفارش واقعی ممنوع.

### چارچوب حاکمیت
NIST AI RMF چهار عملکرد GOVERN، MAP، MEASURE و MANAGE را تعریف می‌کند:
- GOVERN: مسئولیت، سیاست، مالکیت، مجوز، versioning و پاسخگویی.
- MAP: کاربرد، زمینه، وابستگی‌ها، محدودیت‌ها و خطرها.
- MEASURE: آزمون کمی/کیفی، uncertainty، benchmark، پایش و مستندسازی.
- MANAGE: اولویت‌بندی ریسک، کاهش، توقف، اصلاح و بازبینی.
این چهار عملکرد چرخه‌ای و مستمرند، نه checklist یک‌باره.
منابع: NIST AI RMF 1.0 https://nvlpubs.nist.gov/nistpubs/ai/NIST.AI.100-1.pdf ؛ NIST AI RMF Core https://airc.nist.gov/airmf-resources/airmf/5-sec-core/

### Brain Contract
هر مغز باید قرارداد نسخه‌دار و قابل اعتبارسنجی داشته باشد که حداقل شامل:
brain_id، brain_version، input_schema_version، output_schema_version، as_of_time، event_time، published_at، ingested_at، available_at، source_refs، coverage، quality_status، evidence_vector، uncertainty، limitations، abstention_reason، dependency_refs، computation_version و audit_id باشد.
خروجی صرفاً عدد/label نیست. محدوده پوشش، provenance، زمان و دلیل abstention باید همراه آن باشد. Contract validation باید قبل از پذیرش خروجی انجام شود.

### کیفیت داده: ابعاد مستقل
- accuracy/validity
- completeness
- timeliness/freshness
- schema/type compatibility
- uniqueness/duplicate control
- timestamp integrity
- provenance/traceability
- universe/venue coverage
- license/usage constraints
- point-in-time availability
- revision/retraction lineage
کیفیت به یک امتیاز ترکیبی تقلیل داده نشود. داده ممکن است از نظر عددی معتبر ولی stale باشد؛ برای تحلیل تاریخی مناسب، اما برای تصمیم لحظه‌ای نامناسب. Missing ≠ zero و UNKNOWN حفظ شود.
TensorFlow Data Validation قابلیت schema-based validation، anomaly detection، training-serving skew و drift detection را فراهم می‌کند؛ این ابزار نمونه مرجع است، نه الزام به استفاده از TFDV در پروژه.
منابع: https://www.tensorflow.org/tfx/guide/tfdv ؛ https://www.tensorflow.org/tfx/data_validation/get_started

### چهار لایه تست
1. Data Tests: OHLC/units/ranges، duplicate، missing intervals، timestamp، schema، provenance، license و coverage.
2. Brain/Component Tests: unit tests، boundary cases، malformed inputs، missing data، UNKNOWN، OOD، determinism، calibration و abstention.
3. Integration/Cross-Brain Tests: contract compatibility، temporal alignment، dependency graph، duplicate evidence، shared-source dependence، UNKNOWN propagation، conflict handling و failure propagation.
4. System Tests: provider outage، stale feed، schema migration، latency، reconnect، kill switch، rollback، restart/recovery و SHADOW_ONLY enforcement.
Google ML Test Score paper 28 tests/monitoring needs برای production readiness مطرح می‌کند؛ تست زیرساخت، داده، مدل و پایش همگی لازم‌اند.
منابع: Breck et al., The ML Test Score (2017), IEEE Big Data https://doi.org/10.1109/BigData.2017.8258038 ؛ Google Research https://research.google/pubs/the-ml-test-score-a-rubric-for-ml-production-readiness-and-technical-debt-reduction/

### Cross-Brain contracts و dependency
نمونه آزمون‌های ضروری:
- Macro ↔ Market Regime: publication/available time و revision alignment.
- On-chain ↔ Smart Money Flow: internal transfers، entity labels و double counting.
- Derivatives ↔ Liquidation: instrument identity، venue، contract multiplier و event-time alignment.
- Order Book ↔ Execution Simulator: snapshot sequence، latency و book validity.
- Asset Lifecycle ↔ Historical Memory: identity lineage، ticker migration، delisted assets.
- Opportunity ↔ Risk Governance: hard constraints و rejection propagation.
- Manipulation ↔ Evidence Fusion: suspicious pattern هرگز به اثبات قطعی تبدیل نشود.
دو مغز متکی بر یک منبع مشترک دو شاهد مستقل نیستند. dependency graph، source lineage و correlation/dependence باید در evidence registry ثبت شود تا double counting رخ ندهد.

### Conflict and failure behavior
- شواهد همسو: توافق همراه provenance و استقلال بررسی‌شده ثبت شود.
- تعارض: حذف یا میانگین‌گیری پنهان ممنوع؛ domain competency، quality، timing و dependency بررسی شود.
- UNKNOWN: به خروجی نهایی propagate شود؛ به صفر یا جهت تبدیل نشود.
- OUT_OF_DOMAIN: خارج از دامنه اعتبار مغز اعلام شود.
- مغز/منبع حیاتی unavailable: downstream output محدود یا متوقف شود.
- stale/incompatible schema/temporal mismatch: داده تا رفع مشکل quarantine شود.
- نقض SHADOW_ONLY: مسیر مربوط fail-closed و متوقف شود.
NO_CLEAR_SIGNAL و INSUFFICIENT_DATA نیز خروجی معتبرند.

### Training-serving skew و reproducibility
Google Rules of ML توصیه می‌کند زیرساخت مستقل از مدل تست شود، ویژگی‌های واقعی زمان serving ثبت و با training مقایسه شوند، و مدل روی داده‌های زمانی پس از دوره آموزش ارزیابی شود. training-serving skew می‌تواند از pipeline متفاوت، تغییر داده یا feedback loop ایجاد شود.
برای Genesis: schema و transform نسخه‌دار، fixed-model deterministic replay، logged serving features، temporal holdout، walk-forward و feature parity لازم‌اند.
منبع: https://developers.google.com/machine-learning/guides/rules-of-ml

### Acceptance Gates
G0 Identity & Contract: شناسه، نسخه، schema، مالکیت و scope.
G1 Data Quality: validity، provenance، timestamp، coverage و license.
G2 Component Tests: unit، boundary، failure و determinism.
G3 Historical/PIT: replay بدون look-ahead، survivorship و leakage.
G4 Cross-Brain: contract، time alignment، dependencies، conflict و UNKNOWN.
G5 Shadow Stability: پایداری، auditability، fail-closed و SHADOW_ONLY.
G6 Independent Acceptance: گزارش مستقل، issues، limitations، sign-off و rollback plan.
شکست Gate حیاتی با امتیاز خوب Gate دیگر جبران نمی‌شود. PENDING مساوی PASS نیست و نبود آزمون به معنی قبولی نیست.

### Acceptance dashboard
برای هر مغز گزارش مجزا: Data Quality، Schema Compatibility، Point-in-Time Integrity، Component Tests، Cross-Brain Tests، Shadow Stability، Open Critical Issues، Test Coverage، Version/Artifact Hash و Acceptance Decision.
وضعیت‌ها: PASS، FAIL، UNKNOWN، PENDING، NOT_APPLICABLE با دلیل مستند. تصمیم نهایی ACCEPTED/REJECTED/PENDING؛ همه نتایج باید قابل بازتولید باشند.

### System-level acceptance
- نسخه V23.0.334 ثابت و hash/config قابل ثبت باشد.
- ۱۳ ویژگی مدل پایه دقیقاً حفظ شوند.
- Extended models مستقل باشند.
- تمام خروجی‌ها و مسیرها SHADOW_ONLY باشند؛ هیچ order submission مجاز نیست.
- Evidence Registry provenance، timestamp، dependency و uncertainty را حفظ کند.
- conflict resolution تعارض‌ها را پنهان نکند.
- kill switch، fail-closed و rollback آزموده شوند.
- UNKNOWN، OUT_OF_DOMAIN، INSUFFICIENT_DATA و NO_CLEAR_SIGNAL حفظ شوند.
- اتصال Radar و وزن هدف ۳۵٪ تا پذیرش مستقل همه Gateها ممنوع بماند.

### معیارهای آزمون و گزارش
Data contract pass rate، schema anomaly rate، missingness، duplicate rate، stale-data rate، timestamp violations، provenance coverage، PIT leakage count، training-serving feature parity، deterministic replay parity، dependency/duplicate-evidence detection، UNKNOWN propagation correctness، fail-closed success، rollback success، critical issue count و shadow stability duration به‌صورت جداگانه گزارش شوند. آستانه‌ها باید بر اساس نوع داده و ریسک تعیین و نسخه‌بندی شوند؛ threshold یا وزن دلخواه سراسری ساخته نشود.

### محدودیت فعلی پروژه
Brain Contract نهایی در کد، جامعیت data quality tests، integration tests، cross-brain dependency tests، system failover/rollback tests و acceptance sign-off در V23.0.334 انجام/تأیید نشده‌اند. این درس فقط استاندارد آموزشی و طراحی پذیرش را ثبت می‌کند؛ هیچ تست واقعی روی کل پروژه در این مرحله ادعا نمی‌شود و هیچ کدی تغییر نکرده است.

### وضعیت پس از درس ۶۲
- آموزش مفهومی: تکمیل شد.
- Brain Contract نهایی و schema registry: انجام/تأیید نشده.
- Data quality test suite جامع: انجام/تأیید نشده.
- Cross-Brain integration suite: انجام/تأیید نشده.
- System resilience/fail-closed/rollback tests: انجام/تأیید نشده.
- مستقل acceptance sign-off: صادر نشده.
- نسخه V23.0.334 ثابت؛ SHADOW_ONLY؛ سفارش واقعی ممنوع.
- مدل پایه ۱۳ ویژگی دست‌نخورده؛ Extended مستقل.
- اتصال Radar و وزن ۳۵٪ تا عبور از همه Gateها ممنوع.
- درس بعدی: STORM_GENESIS_FINAL_SYSTEM_BLUEPRINT_AND_COMPLETION_GATES.


## ۲۹) درس ۶۳ — STORM_GENESIS_FINAL_SYSTEM_BLUEPRINT_AND_COMPLETION_GATES
تاریخ ثبت: ۲۰۲۶-۱۱-۲۸
وضعیت: آموزش مفهومی دوره تکمیل شد؛ معماری هدف، نه ادعای وجود همه اجزا در V23.0.334. ممیزی، پیاده‌سازی، آزمون و پذیرش واقعی پس از دوره باید انجام شود.

### هدف و مرزبندی
جمع‌بندی معماری کلان، جریان داده، مغزهای تخصصی، Evidence Registry، conflict resolution، risk governance، shadow output و معیارهای پذیرش نهایی. پایان دوره آموزشی به معنی تکمیل نرم‌افزار، آموزش واقعی مدل‌ها، اثبات سودآوری یا مجوز اتصال Radar نیست.
نسخه V23.0.334 ثابت؛ SHADOW_ONLY؛ مدل پایه ۱۳ ویژگی دست‌نخورده؛ Extended Models مستقل؛ سفارش واقعی و آزمایشی ممنوع؛ اتصال Radar و وزن هدف ۳۵٪ تا پذیرش همه Gateها ممنوع.

### معماری هدف
1. Data Acquisition: exchange market data، macro، news/events، on-chain، derivatives، trades/order book؛ با rate-limit، retry، schema version و source-specific adapters.
2. Identity & Provenance: asset/token/instrument/venue identity، lineage، contract specifications، license، raw immutable archive، timestamps و data-quality dimensions.
3. Point-in-Time Governance: event_time، publication_time، ingestion_time، available_at و revision lineage؛ replay فقط با داده‌ای که تا decision_time واقعاً available بوده.
4. Specialist Brains: Market/Regime، Smart Money/Flow، On-chain، Derivatives/Liquidations، Order Book/Microstructure، News/Geopolitical، Asset Lifecycle/Historical Memory، Manipulation/Systemic Risk و سایر مغزهای تخصصی تعریف‌شده در درس‌های قبلی.
5. Evidence Registry & Dependency Graph: provenance، source lineage، dependency، uncertainty، coverage، limitations، model/version references؛ جلوگیری از double counting شواهد وابسته.
6. Decision-support layer: Opportunity Discovery، Conflict Resolution، Portfolio Risk Governance، Execution Cost Simulator و lifecycle monitoring.
7. Shadow Output & Audit: candidate/evidence/risk/cost/uncertainty/abstention/reason؛ ثبت append-only و بدون ارسال سفارش.
8. Radar Integration Gate: فقط پس از پذیرش مستقل و مستند؛ وزن هدف ۳۵٪ هدف معماری است، نه مقدار قابل اعمال پیش از قبولی.

### جریان داده end-to-end
Acquire → Immutable Raw Archive → Identity/Schema/Provenance → Point-in-Time Validation → Specialist Feature/Brain Processing → Evidence Registry → Dependency-aware Conflict Resolution → Opportunity/Risk/Execution-Cost Assessment → Shadow Decision & Audit → Acceptance Gate → (در آینده و فقط پس از مجوز مستقل) Radar.
هر مرحله باید input/output contract، version، timestamp، failure semantics و audit reference داشته باشد. داده ناقص، stale، خارج از دامنه یا غیرقابل‌ردیابی نباید بی‌صدا به مرحله بعد عبور کند.

### الزامات طراحی کلان
- Governance مستمر در کل چرخه عمر؛ NIST AI RMF چهار عملکرد GOVERN، MAP، MEASURE و MANAGE را تعریف می‌کند و governance را cross-cutting می‌داند.
- Training/Serving parity: ویژگی‌های واقعاً استفاده‌شده در serving ثبت و با training مقایسه شوند؛ آزمون روی داده‌های زمانی بعد از دوره آموزش لازم است.
- Data collection: rate limits و exchange-specific endpoint constraints رعایت شوند؛ OHLCV داده مشتق‌شده و عموماً کندتر از trades/order books است.
- Order book: snapshot و incremental events با sequence/update IDs همگام شوند؛ gap باعث invalidation و resync شود.
- Testing: داده، مدل، زیرساخت، integration، monitoring، rollback و رفتار failure آزموده شوند؛ صرف accuracy مدل کافی نیست.

### قوانین غیرقابل تغییر
1. نسخه V23.0.334 ارتقا داده نشود.
2. تمام مسیرها SHADOW_ONLY باشند؛ هیچ order submission واقعی یا آزمایشی مجاز نیست.
3. مدل پایه با همان ۱۳ ویژگی موجود حفظ شود؛ هیچ بازنویسی یا افزودن ویژگی به مدل پایه بدون تصمیم و تست جداگانه.
4. Extended Models مستقل باشند و مدل پایه را جایگزین نکنند.
5. هیچ خروجی بدون point-in-time validity به تصمیم تاریخی راه پیدا نکند.
6. asset identity، venue، market_type، quote، source و lineage مخلوط نشوند.
7. Top100 تاریخی باید شامل delisted/failed/migrated assets باشد؛ survivorship bias پذیرفته نیست.
8. UNKNOWN، INSUFFICIENT_DATA، OUT_OF_DOMAIN و NO_CLEAR_SIGNAL حفظ شوند.
9. شواهد وابسته دوبار شمرده نشوند؛ تعارض‌ها پنهان یا با میانگین‌گیری دلخواه حذف نشوند.
10. داده مصنوعی صرفاً برای unit test مجاز است، نه به‌عنوان شاهد بازار یا داده تاریخی واقعی.
11. هر ادعای عملکرد با benchmark، temporal holdout، walk-forward و uncertainty همراه باشد.
12. Radar و وزن هدف ۳۵٪ تا پذیرش مستقل تمام Gateهای حیاتی ممنوع بماند.

### مراحل تکمیل واقعی پس از آموزش
A. Source/Version Audit: دریافت و تثبیت دقیق سورس V23.0.334، manifest، hashes، config و inventory کد/مدل/داده.
B. Data Audit: بررسی provenance، licenses، historical universe، delisted assets، coverage، timestamp، quality و gaps.
C. Contract Layer: تعریف و نسخه‌بندی Brain Contracts، schema registry، error/abstention semantics و audit format.
D. Data Pipelines: تکمیل ingestion، raw archive، identity resolution، point-in-time joins، replay و quality monitors.
E. Specialist Brains: ممیزی وجود واقعی هر مغز؛ تکمیل فقط موارد غایب یا ناقص؛ unit/component tests.
F. Integration: dependency graph، temporal alignment، conflict tests، UNKNOWN propagation، duplicate evidence و fail-closed.
G. Historical Validation: walk-forward، purging، embargo، point-in-time replay، survivorship controls، calibration و OOS baselines.
H. Shadow Validation: بدون سفارش؛ stability، drift، latency، coverage، error/abstention rates، outage/recovery و auditability.
I. Independent Acceptance: تمام Gateها، critical issues، limitations، rollback، hashes و sign-off مستند شوند.

### Acceptance Gates نهایی
G0 Identity/Version/Scope: نسخه، artifact hashes، config و هدف سیستم تثبیت شده.
G1 Data Governance: provenance، license، identity، point-in-time و coverage قابل‌قبول.
G2 Contract/Component: schema، unit، boundary، determinism، error و abstention tests.
G3 Model/Historical: temporal holdout، walk-forward، leakage، survivorship، calibration و benchmark tests.
G4 Cross-Brain: dependency، temporal alignment، evidence independence، conflict و UNKNOWN propagation.
G5 System Safety: SHADOW_ONLY enforcement، no-order path، kill switch، fail-closed، recovery و rollback.
G6 Shadow Stability: دوره کافی و از پیش تعریف‌شده، پایش و گزارش همه خطاها و drift.
G7 Independent Sign-off: هیچ critical blocker باز نباشد؛ تمام نتایج بازتولیدپذیر و مستند باشند.
PENDING مساوی PASS نیست؛ عدم اجرای آزمون، قبولی محسوب نمی‌شود؛ شکست Gate حیاتی با عملکرد خوب در Gate دیگر جبران نمی‌شود.

### معیارهای گزارش نهایی
Data coverage/quality، PIT violations، provenance completeness، historical-universe coverage، training-serving parity، model calibration و OOS performance، opportunity precision/recall/lead time، net-cost estimation error، fill/impact uncertainty، cross-brain dependency errors، UNKNOWN/abstention rates، system uptime/latency، fail-closed/rollback tests، shadow stability و تعداد critical open issues جداگانه گزارش شوند. آستانه‌ها باید متناسب با ریسک و نوع داده، پیش از ارزیابی تعریف و نسخه‌بندی شوند؛ امتیاز یا وزن ترکیبی دلخواه ساخته نشود.

### منابع معتبر
- NIST AI Risk Management Framework 1.0 و وضعیت بازنگری Framework: GOVERN/MAP/MEASURE/MANAGE، مدیریت ریسک در سراسر چرخه عمر. https://www.nist.gov/itl/ai-risk-management-framework ؛ https://nvlpubs.nist.gov/nistpubs/ai/NIST.AI.100-1.pdf
- Google Rules of Machine Learning: ثبت featureهای serving، training-serving skew و آزمون روی داده پس از دوره آموزش. https://developers.google.com/machine-learning/guides/rules-of-ml
- Breck et al., The ML Test Score (IEEE Big Data 2017): ۲۸ تست و نیاز پایش برای آمادگی تولید ML. https://research.google/pubs/the-ml-test-score-a-rubric-for-ml-production-readiness-and-technical-debt-reduction/ ؛ https://doi.org/10.1109/BigData.2017.8258038
- CCXT Manual: exchange-specific rate limits، throttling، تفاوت first-order trades/order books و second-order OHLCV و latency داده مشتق‌شده. https://docs.ccxt.com/docs/manual
- Binance Spot WebSocket Streams: snapshot/incremental synchronization، update IDs، sequence gaps و محدودیت depth snapshot. https://github.com/binance/binance-spot-api-docs/blob/master/web-socket-streams.md
- Google ML Productionization: logging، monitoring، alerting، drift، latency و outage monitoring. https://developers.google.com/machine-learning/managing-ml-projects/production
این منابع چارچوب‌های عمومی‌اند؛ پیاده‌سازی باید با schema و مقررات هر provider/venue و نسخه زمان استفاده تطبیق داده شود.

### وضعیت واقعی پروژه در پایان آموزش
- آموزش مفهومی درس‌های ۲۱ تا ۶۳ در آرشیو ثبت شده؛ درس‌های ۱ تا ۲۰ در آرشیو فعلی جزئیات مستقل و قابل‌تأیید ندارند و باید در صورت نیاز از تاریخچه بازیابی شوند.
- وجود و تکمیل تمام مغزهای معماری هدف در کد V23.0.334 تأیید نشده است.
- داده فعلی گزارش‌شده: ۱۹ دارایی و ۳۹۰٬۵۴۶ کندل؛ برای هدف جامع بازار و Top100 تاریخی کافی نیست.
- Top100 historical membership در load_examples اعمال نشده؛ historical delisted universe و پوشش ۲۰۱۵–۲۰۲۱ ناکافی است.
- pipeline کامل L1/L2/L3، مشتقات، news/event و on-chain point-in-time در پروژه تأیید نشده است.
- execution replay، fill model و market-impact calibration تأیید نشده‌اند.
- Brain Contract نهایی، cross-brain integration suite و system acceptance suite تأیید نشده‌اند.
- مدل‌های shadow candidate قبلی به‌تنهایی پذیرش یا سودآوری را اثبات نمی‌کنند.
- هیچ اتصال جدیدی به Radar یا وزن ۳۵٪ انجام نشده و نباید پیش از عبور از Gateها انجام شود.
- هیچ کدی در این درس تغییر نکرده است؛ این درس معماری و برنامه تکمیل را ثبت می‌کند.

### پایان دوره آموزشی
درس ۶۳ آخرین درس برنامه ۶۳ درسی است. آموزش مفهومی Storm Genesis پایان یافت؛ مرحله بعدی، ممیزی و تکمیل عملی پروژه با اولویت کیفیت داده، قراردادها، تست‌ها و پذیرش مستقل است. پایان دوره به معنی پایان توسعه یا آماده‌بودن برای Radar نیست.


---

# تصمیم معماری پس از درس ۶۳ — STORM GENESIS AS AN INDEPENDENT RADAR CANDIDATE REVIEWER
تاریخ ثبت: ۲۰۲۶-۱۱-۲۸
وضعیت: تصمیم جدید کاربر؛ جایگزین هدف قبلیِ ورود Storm Genesis به موتور/وزن‌دهی Radar

## تصمیم اصلی
Storm Genesis نباید بخشی از موتور کشف، تولید فهرست، فیلتر، رتبه‌بندی یا انتخاب Radar باشد. Radar مستقل باقی می‌ماند و دارایی‌ها/فرصت‌های کاندید خود را با منطق خودش کشف و معرفی می‌کند.
Storm Genesis یک مغز مستقلِ ارزیاب/بازبین (Independent Candidate Reviewer / Sidecar) است که کاندید معرفی‌شده توسط Radar را دریافت می‌کند، بر اساس دانش و چارچوب‌های ۶۳ درس و شواهد داده‌ای موجود ارزیابی می‌کند و فقط نتیجه ارزیابی را به‌عنوان اطلاعات جانبی کنار همان ارز نمایش می‌دهد.
این اتصال صرفاً رابط درخواست/پاسخ و نمایش نتیجه است؛ Storm اجازه ندارد فهرست، کشف، ترتیب، امتیاز داخلی، threshold یا تصمیم اصلی Radar را تغییر دهد. هدف قبلیِ وزن ۳۵٪ در Radar لغو شده و دیگر معیار طراحی نیست.

## گردش کار جدید
1. Radar طبق منطق فعلی خودش یک candidate معرفی می‌کند.
2. یک درخواست ارزیابی read-only به Storm Genesis فرستاده می‌شود؛ شناسه دارایی/ابزار، venue، market_type، quote، زمان تصمیم، افق و شواهد/دلیل معرفی Radar همراه آن است.
3. Storm هویت دارایی و کیفیت/زمان دسترسی داده را مستقل بررسی می‌کند.
4. مغزهای تخصصی مرتبط با دارایی و افق زمانی، شواهد مستقل و محدودیت‌های خود را گزارش می‌کنند.
5. Evidence Registry و dependency graph وابستگی و دوباره‌شماری شواهد را کنترل می‌کنند؛ تعارض‌ها و داده‌های مفقود آشکار می‌مانند.
6. Storm verdict، امتیاز معتبر در بازه ۱ تا ۱۰ (در صورت امکان)، confidence، coverage، دلایل، هشدارها، افق زمانی، زمان انقضا/بازبینی و نسخه ارزیاب را برمی‌گرداند.
7. Radar فقط این نتیجه را کنار candidate نمایش می‌دهد. عدم پاسخ Storm یا شکست سرویس نباید رفتار اصلی Radar را تغییر دهد؛ وضعیت ارزیابی «در انتظار/نامشخص» نمایش داده می‌شود.

## خروجی پیشنهادی برای هر candidate
- asset_id / instrument_id و symbol نمایشی
- review_id و candidate_id مرجع از Radar
- reviewed_at و decision_time
- horizon و اعتبار زمانی نتیجه
- verdict: APPROVE، REJECT، یا INSUFFICIENT_DATA / UNKNOWN
- score_1_to_10: عدد صحیح ۱ تا ۱۰ فقط وقتی ارزیابی از حداقل کفایت داده و اعتبار عبور کرده؛ در غیر این صورت null و نمایش «—»
- confidence: جدا از score؛ نشانگر اطمینان/کالیبراسیون ارزیابی
- evidence_coverage و data_quality: جداگانه، نه ادغام پنهان در یک عدد
- domain_evidence: خروجی هر مغز تخصصی، منبع، timestamp، محدودیت و وضعیت
- positive_factors، negative_factors، blockers و conflict_summary
- reason_codes و توضیح قابل ممیزی برای verdict
- expires_at / recheck_conditions / invalidation_conditions
- reviewer_version، model_version و data_snapshot/provenance references

## معنای دقیق verdict
- APPROVE / ✓ تأیید: شواهد موجود برای عبور candidate از معیارهای ارزیابی در افق مشخص کافی و قابل دفاع‌اند؛ این به معنی توصیه خرید، تضمین رشد یا اجازه اجرای معامله نیست.
- REJECT / ✕ رد: یک blocker معتبر یا شواهد منفی مستقل و کافی با معیارهای از پیش تعیین‌شده وجود دارد؛ علت رد باید قابل توضیح و بازبینی باشد.
- INSUFFICIENT_DATA / UNKNOWN / ⏸ نامشخص: داده ناکافی، هویت نامطمئن، خارج از دامنه، تضاد حل‌نشده یا confidence/coverage نامعتبر؛ مجبور به تأیید یا رد نمی‌شویم.
نبود اطلاعات به معنی رد دارایی نیست. وضعیت نامشخص نباید با score مصنوعی یا صفر پنهان شود.

## سیاست امتیاز ۱ تا ۱۰
Score رتبه‌بندی مستقل Radar یا احتمال سود نیست؛ خلاصه‌ای قابل فهم از کیفیت شواهد و اعتبار candidate در افق و زمان ارزیابی است.
- امتیاز نباید میانگین ساده یا جمع وزن‌های سلیقه‌ای مغزها باشد.
- ابتدا بردار شواهد مستقل، وابستگی‌ها، hard blockers، پوشش داده و عدم‌قطعیت محاسبه و ثبت می‌شود.
- نگاشت به مقیاس ۱ تا ۱۰ باید روی candidateهای تاریخی با برچسب‌های مشخص و نقطه‌زمانی معتبر، با walk-forward، purging/embargo و holdout زمانی کالیبره و اعتبارسنجی شود.
- برچسب تاریخی باید outcome و افق را صریح کند و هزینه‌ها، liquidity و امکان‌پذیری را در صورت مرتبط بودن لحاظ کند؛ نتیجه‌های آینده در زمان تصمیم قابل مشاهده فرض نشوند.
- آستانه‌های APPROVE/REJECT و نگاشت score باید پیش از ارزیابی نسخه‌بندی شوند و فقط از validation زمانی استخراج شوند؛ اگر داده برای کالیبراسیون کافی نیست، score کالیبره‌شده ادعا نشود.
- score و confidence دو مفهوم متفاوت‌اند: score کیفیت/ارزیابی candidate را خلاصه می‌کند؛ confidence نشان می‌دهد این ارزیابی با چه میزان پوشش و قابلیت اتکا تولید شده است.
- ارزیابی به افق وابسته است؛ یک ارز ممکن است در افق کوتاه رد و در افق بلند نامشخص یا تأیید شود. افق باید همراه score نمایش داده شود.

## حوزه‌های شواهد مورد استفاده
بسته به قابلیت داده و تناسب، شامل market regime، ساختار و رفتار قیمت، relative strength و breadth، liquidity و flow، derivatives/funding/open interest/liquidations، order-book و trades، on-chain، news/events، macro/geopolitical، asset lifecycle و historical analogues، manipulation/systemic risk، opportunity lifecycle، portfolio/risk و execution-cost feasibility است.
همه حوزه‌ها برای همه دارایی‌ها الزاماً در دسترس نیستند؛ نبود داده باید صریحاً گزارش شود، نه اینکه از سایر حوزه‌ها جعل یا استنتاج قطعی شود.

## مرزهای ایمنی و حاکمیتی
- نسخه پروژه V23.0.334 ثابت بماند.
- تمام ارزیابی‌ها SHADOW_ONLY هستند؛ هیچ order واقعی یا آزمایشی ارسال نمی‌شود.
- مدل پایه ۱۳ ویژگی دست‌نخورده می‌ماند؛ Extended Models مستقل باقی می‌مانند.
- Radar مستقل می‌ماند؛ Storm خروجی اصلی Radar را mutate، حذف، مرتب یا وزن‌دهی نمی‌کند.
- هدف وزن ۳۵٪ Radar لغو شد؛ به هیچ کد، config یا وزن جدیدی تبدیل نشود.
- failure/timeout سرویس Storm نباید موجب حذف candidate یا توقف Radar شود؛ fallback صرفاً وضعیت reviewer unavailable/pending را نمایش دهد.
- داده point-in-time، source provenance، identity lineage، UNKNOWN/OOD و audit log الزامی‌اند.
- candidate review تکرارشونده باید idempotent/deduplicated باشد و تاریخچه append-only حفظ شود.
- هر تغییر verdict باید timestamp، evidence delta، model/data version و reason codes داشته باشد.
- امتیاز بالا به معنی پیشنهاد معامله نیست؛ UI باید این تفاوت را روشن کند.

## نمونه نمایش مفهومی در Radar
BTC  | Storm: ✓ تأیید | 8/10 | افق: 4h | اطمینان: بالا
XYZ  | Storm: ✕ رد | 2/10 | افق: 4h | دلیل: blocker نقدشوندگی/کیفیت داده
ABC  | Storm: ⏸ نامشخص | — | افق: 4h | دلیل: داده مشتقات/هویت ناکافی
این‌ها مثال قالب UI هستند، نه ارزیابی یا امتیاز واقعی هیچ دارایی.

## Gateهای پذیرش معماری جدید
R0: اثبات استقلال Radar از Storm در کشف/ترتیب/فیلتر.
R1: Candidate Review API/contract read-only و versioned.
R2: identity، point-in-time و provenance کامل برای هر review.
R3: تعریف و آزمون verdict سه‌حالته و abstention.
R4: score calibration با historical point-in-time labels و walk-forward.
R5: explainability، reason codes، evidence trace و audit log.
R6: timeout/failure isolation؛ Radar مستقل و پایدار بماند.
R7: UI badge/score کنار candidate بدون تغییر منطق Radar.
R8: SHADOW_ONLY و no-order enforcement در کل مسیر.
تا عبور از Gateها هیچ ادعایی درباره آماده‌بودن اتصال یا اعتبار score نکنیم.

## ترتیب اجرای به‌روزشده
اول ممیزی واقعی سورس V23.0.334 و Radar/Storm interfaces؛ بعد طراحی contract و failure isolation؛ سپس ساخت evaluation pipeline و data readiness؛ سپس کالیبراسیون score روی داده تاریخی point-in-time؛ بعد integration فقط برای نمایش جانبی؛ در پایان shadow replay و acceptance tests.
این تصمیم، معماری پس از درس ۶۳ را به‌روزرسانی می‌کند و هر اشاره قبلی به وزن‌دهی Storm Genesis در Radar را از این تاریخ منسوخ می‌سازد.


---

# ممیزی عملی اولیه V23.0.334 و طراحی STORM GENESIS INDEPENDENT REVIEWER SIDECAR
تاریخ ممیزی: ۲۰۲۶-۱۱-۲۸
نوع کار: خواندن سورس بسته‌های موجود، تحلیل مسیر Radar/UI، اجرای تست‌های محدود و ثبت شکاف‌ها
وضعیت: ممیزی پایه تکمیل شد؛ هیچ سورس اصلی یا رفتار Radar در این مرحله تغییر نکرده است.

## ۱. هویت و صحت بسته‌های ممیزی‌شده
- بسته سورس V23.0.334: `TradingSignalAIPro_V23.0.334_STORM_GENESIS_DATA_QUALITY (1)(2).zip`
  - SHA-256: `889261c9f62f8e5e968ef56eede6d016dc2130c7e5e1a8c6187aa117fe67f1e3`
  - ۱٬۴۹۹ ورودی ZIP؛ آزمون CRC با zipfile.testzip بدون خطا؛ مقدار VERSION داخل سورس: `23.0.334`.
- الحاقیه Event Engine و Candle Bridge:
  - ZIP: `StormGenesis_Full_Engine_V23.0.334_PATCH_v2(1).zip`
  - SHA-256: `e5c07effec4e662ac737858ff21e06caea11351114c82a78a1af724a969a55d0`
  - این ZIP یک overlay جداست و داخل ZIP سورس اصلی وجود ندارد؛ نصب‌شده فرض نمی‌شود.
- بسته داده/آرتیفکت‌های آموزش کندل:
  - ZIP: `StormGenesis_Candles_Training_2026-11-27.zip`
  - SHA-256: `a5a7000697a8fba97745fb897e73a91aefa85b61d01b0d57ec19468aa221b4ed`
  - شامل گزارش‌ها، manifest، اسکریپت آموزش و joblibهاست؛ دیتابیس خام SQLite داخل آن نیست.
- بسته آرتیفکت سازگار با API تاریخی V23.0.334:
  - ZIP: `StormGenesis_V23.0.334_COMPATIBLE_SHADOW_PACKAGE.zip`
  - SHA-256: `0b3a72b5e0ca5ca7edb28dcce92e1f40b977159c03db5114b27f222b924fbb15`
  - فقط دو آرتیفکت ۵m/۱h و ۱d/۳۰d و metadata آن‌ها را دارد.

## ۲. یافته‌های واقعی درباره Radar
- API فعلی `GET /api/scout` در `backend/api.py` مستقیماً `scout.get_state()` را برمی‌گرداند.
- `backend/scout.py::scan_once` کاندیدها را جمع‌آوری، اعتبارسنجی و امتیازدهی می‌کند و دسته‌های رادار را می‌سازد.
- آیتم کاندید شامل symbol/base، جهت، قیمت، score رادار، منابع، ویژگی‌های Scout و پرچم‌های داده/ریسک است؛ اما قرارداد کامل هویت دارایی و سری خام OHLCV نقطه‌زمانی در خود آیتم کاندید وجود ندارد.
- ویژگی‌های `item.features` ویژگی‌های عمومی Scout هستند و معادل قرارداد ۱۳ ویژگی مدل تاریخی یا ۲۵ ویژگی Event Engine نیستند.
- `frontend/app.js::renderStorm` رویداد `tekar:scout-state` را dispatch می‌کند.
- `frontend/opportunity-radar.js` ردیف‌ها را از دسته‌های Radar می‌سازد، تکراری‌ها را حذف و با `profit_focus_rank` یا منطق tier/score خود Radar مرتب می‌کند.
- محل مناسب برای نمایش جانبی Genesis کنار نام ارز در سلول ارز است؛ اما خروجی Genesis نباید وارد sort، filter، membership، count، Radar score یا profit_focus_rank شود.
- نکته UI: عنوان فعلی ستون «امتیاز Storm» در `frontend/index.html` با مقدار `item.score` در کد رندر پر می‌شود؛ این مقدار امتیاز موجود Scout/Radar است، نه ارزیابی مستقل Genesis. هنگام پیاده‌سازی باید عنوان/معنای آن تفکیک شود و امتیاز جدید با نام صریح «Storm Genesis» نمایش داده شود.

## ۳. یافته‌های واقعی درباره Storm Genesis پایه
- ماژول اصلی: `backend/learning/storm_genesis_model.py`.
- نسخه مدل: `storm-genesis-historical-v2`.
- قرارداد ویژگی پایه دقیقاً ۱۳ ویژگی است و نباید تغییر کند:
  `ret_1, ret_3, ret_6, ret_12, ret_24, range_pct, body_pct, upper_wick_pct, lower_wick_pct, volatility_12, volatility_24, trend_efficiency_12, close_location`.
- `predict_shadow(features, artifact_path)` فقط احتمال خام سه کلاس را برمی‌گرداند و آن را صریحاً Shadow-only و بدون اثر بر رتبه/اجرا علامت می‌زند.
- این API verdict از نوع APPROVE/REJECT، امتیاز ۱ تا ۱۰، confidence کالیبره‌شده یا قرارداد مستقل reviewer تولید نمی‌کند.
- Loader تاریخی فعلی membership تاریخی Top100 را از `genesis_universe_snapshots` در زمان ساخت نمونه اعمال نمی‌کند؛ این شکاف همچنان باز است.

## ۴. یافته‌های واقعی درباره الحاقیه Event Engine
- الحاقیه فایل‌های جدید `storm_genesis_event_engine.py` و `storm_genesis_candles_bridge.py` را اضافه می‌کند؛ این‌ها داخل سورس اصلی V23.0.334 نیستند.
- قرارداد Event Engine شامل ۲۵ ویژگی است: ۱۳ ویژگی ساختار قیمت پایه به‌علاوه ویژگی‌های حجم، فشردگی، شکست و زمینه BTC.
- `live_feature_dict` حداقل ۲۵ کندل پیوسته و بسته‌شده را لازم می‌داند و وضعیت عدم کفایت را بازمی‌گرداند.
- `radar_evidence` احتمال‌های جهت و مرحله را با برچسب صریح uncalibrated گزارش می‌کند؛ این خروجی score معتبر ۱ تا ۱۰ یا تأیید/رد کالیبره‌شده نیست.
- activation gate مدل رویدادمحور، شرط‌های جداگانه برای balanced accuracy، early-warning precision/lift، support، تعداد رویدادها و تعداد دارایی‌ها دارد.
- README و MANIFEST الحاقیه گزارش می‌کنند fixture انتهابه‌انتها با داده مصنوعی صرفاً برای smoke test اجرا شده و gate مربوط به pre_pump/pre_dump به علت precision/lift ناکافی رد شده است. این fixture آموزش واقعی بازار محسوب نمی‌شود.
- الحاقیهٔ فعلی هنوز متن legacy مربوط به `target_radar_weight=0.35` و `effective_radar_weight=0.0` دارد. با تصمیم معماری جدید کاربر، هدف ۳۵٪ لغو شده است؛ این فیلد legacy نباید در کد/پیکربندی آینده استفاده شود و باید حذف یا به مفهوم reviewer مستقل با صفر اثر بر Radar تغییر یابد.

## ۵. آرتیفکت‌های تاریخی سازگار و محدودیت آموزش
- بسته سازگار فقط آرتیفکت ۵m/۱h و ۱d/۳۰d دارد؛ ۴h به علت نبودن در TIMEFRAMES نسخه پایه در بسته نصب‌پذیر قرار نگرفته است.
- مدل‌های سازگار از همان قرارداد ۱۳ ویژگی پایه هستند، نه مدل ۲۵ ویژگی Event Engine.
- گزارش‌های همراه: Balanced Accuracy آزمون ۵m/۱h حدود 0.3642 و ۱d/۳۰d حدود 0.3735؛ validation به‌ترتیب حدود 0.3737 و 0.3902. این نتایج محدود و صرفاً shadow candidate هستند و اثبات‌کننده سودآوری یا قابلیت تأیید/رد نیستند.
- metadata موجود فاقد score calibration مستقل و reviewer thresholds تأییدشده است؛ بعضی اطلاعات metadata مانند train_samples و split_ts نیز null هستند.
- گزارش آموزش همراه بسته، داده منبع را ۳۹۰٬۵۴۶ کندل و ۱۹ نماد از ۲۰۲۲-۰۴-۲۹ تا ۲۰۲۶-۱۱-۲۷ توصیف می‌کند؛ تایم‌فریم‌های موجود ۵m، ۱۵m، ۱h و ۴h هستند.
- گزارش همان داده، نبود Top100 تاریخی، نبود historical delisted universe، نبود rank/market-cap snapshots و منبع `legacy_unknown` با provenance تأییدنشده را ثبت می‌کند. این داده برای ادعای پوشش جامع بازار یا بازسازی بدون survivorship bias کافی نیست.
- در فهرست کامل ۳۷۸ فایل قابل‌دسترسی Library در این ممیزی، فایل خام `candles.sqlite3` پیدا نشد. ZIP آموزش شامل خود SQLite نیست. بنابراین import و آموزش واقعی Event Engine روی دیتابیس خام در این ممیزی اجرا نشد؛ وجود گزارش قبلی دیتابیس به‌تنهایی جای فایل خام را برای بازتولید آزمون نمی‌گیرد.

## ۶. تست‌های اجراشده در این ممیزی
- سورس پایه:
  `python -m pytest -q tests/test_v23_0_332_storm_genesis_model.py tests/test_v23_0_333_storm_genesis_2015_archive.py tests/test_v23_0_334_storm_genesis_archive_audit.py`
  نتیجه: **۱۳ passed**.
- الحاقیه Event Engine/Bridge:
  `python -m pytest -q tests/test_storm_genesis_event_engine.py tests/test_storm_genesis_candles_bridge.py`
  نتیجه: **۱۷ passed**.
- جمع تست‌های محدود اجراشده در این ممیزی: **۳۰ passed**.
- گزارش README/MANIFEST الحاقیه از ۲۱۸ تست روی ۴۰ فایل تست خبر می‌دهد؛ آن مجموعه کامل در این ممیزی دوباره اجرا نشده و نباید به‌عنوان نتیجه اجرای مستقل فعلی تلقی شود.
- کل suite پروژه اجرا نشده است؛ نتیجه ۳۰ تست فقط به دو گروه اختصاصی بالا مربوط است.

## ۷. معماری اجرایی جدید Reviewer Sidecar
رابط مستقل پیشنهادی:
Radar Candidate → Read-only Review Request → Identity/PIT/Data Gate → Specialist Evidence → Dependency-aware Evaluation → Calibrated Reviewer Policy → Review Response → UI-only Sidecar.
Radar هیچ ورودی یا خروجی محاسباتی خود را از Storm دریافت نمی‌کند؛ Storm فقط یک پاسخ الحاقی برای همان candidate ارائه می‌دهد.

### قرارداد درخواست
- candidate_id و شناسه پایدار asset/instrument؛ symbol صرفاً شناسه نمایشی است.
- market_type، quote، venue، source و asset identity lineage.
- radar_observed_at، decision_time، requested_at.
- timeframe/horizon.
- closed candle timestamp، available_at و data snapshot/provenance.
- ویژگی‌ها باید دقیقاً از contract نسخه‌دار همان مدل ساخته شوند؛ ویژگی‌های عمومی Scout جایگزین آن‌ها نیستند.

### قرارداد پاسخ
- verdict: APPROVE / REJECT / INSUFFICIENT_DATA / UNKNOWN.
- score_1_to_10: فقط پس از کالیبراسیون OOS معتبر؛ در وضعیت نامشخص null.
- confidence، evidence_coverage و data_quality جداگانه.
- horizon، reviewed_at، expires_at، reason_codes، blockers، evidence references، model/calibration/data versions.
- عدم پاسخ، timeout یا exception Storm به «نامشخص/در انتظار بررسی» تبدیل می‌شود و Radar باید دقیقاً با همان candidateها، ترتیب و امتیاز قبلی باقی بماند.

### قفل امتیازدهی
- هیچ نگاشت سلیقه‌ای از احتمال خام به ۱ تا ۱۰ مجاز نیست.
- نمره، confidence، coverage و data_quality متغیرهای جدا هستند.
- آستانه APPROVE/REJECT و score map باید روی برچسب‌های زمانی معتبر، walk-forward، purging/embargo و holdout مستقل کالیبره و نسخه‌بندی شوند.
- تا فراهم شدن artifact کالیبراسیون و identity/PIT/data gates، خروجی مجاز فقط INSUFFICIENT_DATA/UNKNOWN است؛ نمره با مقدار null نمایش داده می‌شود.
- جهت کاندید (up/down) و افق باید در ارزیابی لحاظ شوند؛ نمی‌توان احتمال پامپ را برای candidate نزولی یا بالعکس به‌عنوان تأیید استفاده کرد.

## ۸. ترتیب کار عملی
1. ساخت Reviewer Contract و تست fail-closed، بدون تغییر Radar.
2. آماده‌سازی داده واقعی و provenance/identity؛ بازیابی فایل خام SQLite از محیط اصلی برای bridge و آموزش واقعی، و رفع شکاف Top100 تاریخی/delisted.
3. آموزش/اعتبارسنجی Event Engine با داده واقعی و عبور از activation gate؛ سپس کالیبراسیون خروجی و طراحی score map مستقل.
4. ایجاد endpoint مستقل و ایزوله؛ timeout/خطا هرگز به `/api/scout` و `scan_once` سرایت نکند.
5. نمایش verdict و score Genesis کنار symbol بدون تغییر ترتیب/عضویت/score رادار.
6. integration tests که قبل/بعد اتصال، candidate IDs، ترتیب، count، Radar score و profit_focus_rank را دقیقاً یکسان اثبات کنند.
7. shadow replay، audit و پذیرش مستقل.

## ۹. وضعیت پایان این مرحله
- ممیزی پایه کد و مسیرهای Radar/UI تکمیل شد.
- ۳۰ تست اختصاصی در دو گروه بالا اجرا و موفق شدند.
- **هیچ کدی در سورس اصلی تغییر نکرده و هیچ endpoint یا UI اتصال جدیدی ساخته/فعال نشده است.**
- Event Engine الحاقیه هنوز مدل تأییدشده واقعی برای reviewer نیست.
- score ۱ تا ۱۰ و verdict قطعی فعلاً قابل فعال‌سازی نیستند؛ نبود calibration و محدودیت داده مانع علمی است.
- وزن ۳۵٪ Radar لغو شده و هیچ وزن، sort یا اثر امتیازی برای Storm Genesis نباید تعریف شود.


---

## ۱۰) ممیزی اجرایی ارزیاب مستقل Storm Genesis — 2026-11-28

### محدوده و نسخه منبع بررسی‌شده
- بسته سورس بررسی‌شده: `TradingSignalAIPro_V23.0.334_STORM_GENESIS_DATA_QUALITY (1)(2).zip`
- اندازه: 3,711,787 بایت
- SHA-256: `889261c9f62f8e5e968ef56eede6d016dc2130c7e5e1a8c6187aa117fe67f1e3`
- نسخه مبنا همچنان `V23.0.334` است؛ هیچ فایل سورس اصلی در این ممیزی تغییر نکرد.

### یافته‌های کد
1. رادار از `backend/scout.py` و `scan_once()` نامزدها را می‌سازد. هر نامزد دست‌کم `symbol`, `direction`, `score`, `phase`, `verified` و شواهد متعدد دارد.
2. مسیر API موجود `GET /api/scout` در `backend/api.py` مستقیماً `scout.get_state()` را برمی‌گرداند.
3. رابط رادار در `frontend/opportunity-radar.js` رویداد `tekar:scout-state` را مصرف می‌کند و از `profit_focus_rank` برای ترتیب نمایشی استفاده می‌کند.
4. در فایل‌های بررسی‌شده هیچ فراخوانی از `storm_genesis_model` یا `storm_genesis_event_engine` داخل مسیر تولید خروجی Scout پیدا نشد؛ endpoint و رابط اختصاصی ارزیاب Genesis نیز در سورس پایه پیدا نشد.
5. مدل تاریخی پایه در `backend/learning/storm_genesis_model.py` از ۱۳ ویژگی OHLC استفاده می‌کند و احتمال سه کلاس `-1/0/1` را برمی‌گرداند. این احتمال‌ها calibration ندارند و به‌تنهایی مجوز نمره ۱ تا ۱۰ یا تأیید/رد نیستند.
6. افزونه Event Engine یک بسته جداگانه است. گزارش آن می‌گوید آزمون end-to-end فقط روی fixture مصنوعی انجام شده و precision/lift کلاس‌های پیش‌حرکت از Gate عبور نکرده‌اند؛ بنابراین promotion مجاز نیست و وزن مؤثر عملیاتی صفر می‌ماند.

### آزمون‌های اجراشده در این ممیزی
- آزمون‌های مدل تاریخی و آرشیو نسخه پایه: **۱۳ passed**.
- آزمون‌های bridge و event engine افزونه: **۱۷ passed**.
- مجموع این دو گروه متمرکز: **۳۰ passed**.
- این نتیجه فقط سلامت آزمون‌های مشخص‌شده را ثابت می‌کند؛ به معنی اجرای کل مجموعه آزمون‌ها، آموزش روی دیتابیس واقعی، calibration یا پذیرش عملیاتی نیست.

### قرارداد معماری جدید — ارزیاب مستقل
- ورودی: snapshot نامزدهای موجود رادار، بدون تغییر در تولید یا انتخاب آن‌ها.
- خروجی: یک رکورد ارزیابی مستقل برای هر نامزد، با شناسه اتصال پایدار، `decision`, `score_1_10`, `confidence`, `horizon`, `evidence`, `reason_codes`, `model_version` و `evaluated_at`.
- تصمیم‌ها: `APPROVE`, `REJECT`, `UNKNOWN`. وضعیت ناکافی/تعارض داده باید `UNKNOWN` باقی بماند.
- نمره ۱ تا ۱۰ فقط پس از تعریف برچسب موفقیت خالص، کالیبراسیون خارج از نمونه و تعیین آستانه‌ها از داده validation/test معتبر مجاز است. پیش از آن `score_1_10=null`.
- اتصال نمایشی باید فقط فیلد جانبی `storm_genesis_evaluation` را اضافه کند؛ candidate membership، ترتیب، `score`, `profit_focus_rank`, تعداد و خروجی‌های رادار نباید تغییر کنند.
- این مغز نه ارز کشف می‌کند، نه رادار را فیلتر/مرتب می‌کند، نه سیگنال معامله صادر می‌کند و نه سفارش می‌فرستد.
- حالت همه خروجی‌ها `SHADOW_ONLY` باقی می‌ماند.

### وضعیت پایان ممیزی
- معماری و مرز اتصال روشن شد.
- هنوز evaluator، calibration، endpoint جانبی، نمایش ۱ تا ۱۰ و integration tests مخصوص عدم‌تغییر رادار ساخته نشده‌اند.
- گام بعد: پیاده‌سازی evaluator fail-closed و تست قراردادی آن در یک patch مستقل سازگار با `V23.0.334`؛ سپس replay تاریخی و calibration پیش از فعال‌کردن نمره.


---

# ۱۱) ماتریس تبدیل دانش به قابلیت اجرایی — Knowledge-to-Code Matrix
تاریخ: ۲۰۲۶-۱۱-۲۸ | نسخه هدف: V23.0.334
وضعیت: طراحی اولیه؛ نه پیاده‌سازی و نه اعتبارسنجی مدل.
مرز ثابت: Radar مستقل candidateها را کشف و مرتب می‌کند. Storm فقط روی candidate ورودی، ارزیابی جانبی انجام می‌دهد. هیچ قابلیت این ماتریس اجازه تغییر عضویت، ترتیب، تعداد، امتیاز یا profit_focus_rank رادار را ندارد.

## ۱۱.۱) قاعده تبدیل درس به کد
هر درس باید به این زنجیره تبدیل شود: هدف قابل‌اندازه‌گیری ← ورودی و provenance ← ویژگی/قانون/مدل نسخه‌دار ← برچسب outcome و افق ← آزمون زمانی و خارج‌ازنمونه ← خروجی قابل‌ممیزی.
برای هر قابلیت، چهار وضعیت جدا ثبت می‌شود: LEARNED (آموزش)، SPECIFIED (مشخصات)، IMPLEMENTED (کد commitشده)، VALIDATED (تست و گزارش OOS). ساخت کلاس یا فایل به‌تنهایی پذیرش نیست.

## ۱۱.۲) درس‌های ۱ تا ۲۰ — شکاف بازیابی
جزئیات کامل و مستقل این درس‌ها در نسخه فعلی آرشیو قابل بازیابی نیست. عنوان یا محتوای آن‌ها را حدس نمی‌زنیم. وضعیت: HISTORY_RECOVERY_REQUIRED؛ تا بازیابی تاریخچه اصلی، طراحی ماژول و آزمون برای این درس‌ها مسدود است. این شکاف باید پیش از اعلام تکمیل نهایی ماتریس ۶۳ درس رفع شود.

## ۱۱.۳) درس‌های ۲۱ تا ۳۸ — رفتار بازار و پیش‌بینی

| درس | قابلیت اجرایی و ورودی ضروری | آزمون پذیرش |
|---|---|---|
| ۲۱ پامپ، دامپ و چرخه | برچسب‌گذاری فاز حرکت با کندل بسته، حجم، نقدشوندگی و هزینه | event precision/recall، تأخیر تشخیص، false alarm |
| ۲۲ حافظه تاریخی | بازیابی رخداد مشابه از تاریخچه point-in-time و هویت پایدار دارایی | جلوگیری از نشت آینده؛ مقایسه با baseline در holdout زمانی |
| ۲۳ روابط پیشرو/پیرو | تحلیل lead-lag بین سری‌های هم‌زمان و بازارهای هم‌هویت | پایداری رژیمی، OOS و کنترل همبستگی کاذب |
| ۲۴ SMART_MONEY_FLOW_BRAIN | استخراج جریان سرمایه از معاملات/دفتر سفارش/on-chain دارای provenance | دقت، پوشش، خطای انتساب و حساسیت منبع |
| ۲۵ انباشت و توزیع | شناسایی فرضیه انباشت/توزیع از قیمت، حجم و جریان معاملات | event evaluation و تفکیک از بازار خنثی |
| ۲۶ رفتار سفارش‌های بزرگ | تشخیص اثر معاملات/سفارش‌های بزرگ با داده venue-specific | replay، precision و عدم تعمیم بین صرافی‌ها |
| ۲۷ شکار نقدینگی و تله‌ها | شناسایی sweep و شکست ناموفق با OHLCV و در صورت وجود order book | نرخ false positive و حساسیت به تعریف سطح |
| ۲۸ MARKET_EVENT_CAUSALITY_BRAIN | ثبت زنجیره رویداد و جداسازی هم‌زمانی از علیت | ترتیب زمانی، confounder و منع ادعای علیت بی‌پشتوانه |
| ۲۹ انتقال رژیم و چرخه | تخمین رژیم/گذار از بازده، نوسان، همبستگی و نقدشوندگی | ماتریس گذار، تأخیر و walk-forward |
| ۳۰ MODEL_CONCEPT_DRIFT_AND_ADAPTATION_BRAIN | پایش drift داده، ویژگی و عملکرد؛ توقف/بازآموزی کنترل‌شده | هشدار کاذب، زمان کشف، rollback و بدون برچسب آینده |
| ۳۱ PREDICTION_RELIABILITY_AND_CONFIDENCE_BRAIN | کالیبراسیون احتمال و confidence مستقل از score ۱ تا ۱۰ | Brier/log-loss، reliability curve، ECE و holdout |
| ۳۲ PRE-MOVE_OPPORTUNITY_DISCOVERY_BRAIN | ارزیابی نشانه پیش‌حرکت فقط روی candidate ورودی Radar | precision در نرخ هشدار ثابت، lead time و false positives |
| ۳۳ MARKET_MOVE_ONSET_PREDICTION_BRAIN | تخمین شروع حرکت در افق مشخص از داده زمان تصمیم | event precision/recall و lead-time distribution |
| ۳۴ BREAKOUT_CONFIRMATION_AND_MOVE_VALIDATION_BRAIN | اعتبارسنجی شکست و تشخیص fakeout؛ داده آینده فقط برای label | جلوگیری از leakage، fakeout rate و هزینه |
| ۳۵ TREND_CONTINUATION_AND_MOVE_EXHAUSTION_BRAIN | تفکیک ادامه روند از فرسودگی با ساختار، حجم و رژیم | تفکیک outcome و calibration خارج نمونه |
| ۳۶ CORRECTION_VS_REVERSAL_INTELLIGENCE | طبقه‌بندی اصلاح درون‌روندی در برابر برگشت روند | برچسب‌گذاری زمان تصمیم، confusion matrix و OOS |
| ۳۷ RECOVERY_AUTHENTICITY_AND_DEAD_CAT_BOUNCE_BRAIN | ارزیابی بازیابی واقعی پس از افت با ساختار/حجم/نقدشوندگی | precision بازیابی پایدار و false recovery |
| ۳۸ EARLY_BULL_CYCLE_DETECTION_BRAIN | تشخیص شواهد اولیه چرخه صعودی با breadth، روند و نقدشوندگی | lead time، false-cycle rate و robustness |

## ۱۱.۴) درس‌های ۳۹ تا ۴۶ — چرخه، عمر دارایی و ریسک بیرونی

| درس | قابلیت اجرایی و ورودی ضروری | آزمون پذیرش |
|---|---|---|
| ۳۹ MULTI_SECTOR_CYCLE_INTELLIGENCE | تخمین فاز چرخه بخش‌ها با taxonomy و universe تاریخی point-in-time | پوشش universe، پایداری و OOS |
| ۴۰ CROSS_SECTOR_CAPITAL_ROTATION_PREDICTOR | برآورد چرخش نسبی سرمایه با بازده، حجم و breadth | lead-lag OOS و baseline |
| ۴۱ FUTURE_MARKET_LEADER_DISCOVERY_BRAIN | ارزیابی ویژگی رهبرشدن فقط برای دارایی معرفی‌شده توسط Radar؛ بدون کشف مستقل | تعریف leader label، universe تاریخی و survivorship audit |
| ۴۲ ASSET_LIFECYCLE_INTELLIGENCE_BRAIN | طبقه‌بندی مرحله عمر و lineage دارایی با migrations/delistings | آزمون symbol reuse، دارایی حذف‌شده و شناسه پایدار |
| ۴۳ MARKET_MANIPULATION_AND_DECEPTION_INTELLIGENCE_BRAIN | هشدار شواهد دست‌کاری از trades، order book، spread و volume | precision معتبر، false alarm و venue-specific validation |
| ۴۴ SYSTEMIC_MARKET_COLLAPSE_AND_EARLY_WARNING_BRAIN | تشخیص تنش سیستمی از correlation، liquidity، spread و volatility | بحران‌های تاریخی، false alarm و lead time |
| ۴۵ GLOBAL_MACRO_LIQUIDITY_AND_MONETARY_POLICY_TRANSMISSION_BRAIN | context کلان با نرخ‌ها، سیاست پولی و زمان واقعی انتشار/اصلاح | point-in-time replay و آزمون تاخیر انتشار |
| ۴۶ GLOBAL_GEOPOLITICAL_RISK_AND_SUPPLY_CHAIN_TRANSMISSION_BRAIN | context رویداد ژئوپلیتیک با منبع، زمان انتشار و exposure mapping | ممیزی منبع و timestamp؛ UNKNOWN در نبود شواهد |

## ۱۱.۵) درس‌های ۴۷ تا ۵۴ — ادغام شواهد و ریسک

| درس | قابلیت اجرایی و ورودی ضروری | آزمون پذیرش |
|---|---|---|
| ۴۷ MULTI_BRAIN_CONFLICT_RESOLUTION_AND_EVIDENCE_FUSION_ENGINE | حل تعارض زیرمدل‌ها با calibration، کیفیت داده و جلوگیری از دوباره‌شماری evidence | conflict tests، missing brain، dependency و abstention |
| ۴۸ MARKET_OPPORTUNITY_DISCOVERY_AND_PRIORITY_ENGINE | بازتعریف اجباری به ارزیابی candidate ورودی؛ هیچ discovery، filter، ranking یا priority برای Radar ندارد | invariant test برابری کامل IDs/order/count/score/profit_focus_rank |
| ۴۹ OPPORTUNITY_LIFECYCLE_AND_MONITORING_ENGINE | پایش انقضای review و stale شدن evidence با reviewed_at/expires_at | expiry، idempotency و عدم تغییر candidate Radar |
| ۵۰ RISK_ADJUSTED_OPPORTUNITY_PORTFOLIO_ENGINE | گزارش context ریسک/هزینه؛ نه ساخت سبد و نه دستور معامله | scenario، sensitivity و برچسب‌گذاری فرض‌ها |
| ۵۱ PORTFOLIO_RISK_GOVERNANCE_AND_CAPITAL_PRESERVATION_BRAIN | هشدار تمرکز/ریسک هم‌بسته؛ بدون تخصیص سرمایه یا سفارش | breach tests و اثبات نبود side effect معاملاتی |
| ۵۲ MARKET_REGIME_ADAPTIVE_RISK_ENGINE | تعدیل شدت هشدار بر اساس رژیم معتبر با hysteresis | stability، false regime switch و walk-forward |
| ۵۳ PORTFOLIO_MONITORING_AND_PERFORMANCE_ATTRIBUTION_ENGINE | attribution آفلاین سهم شواهد/رژیم‌ها در نتیجه review | reconciliation، عدم دوباره‌شماری و subgroup OOS |
| ۵۴ EXECUTION_SIMULATION_AND_REALISTIC_MARKET_IMPACT | شبیه‌سازی لغزش/هزینه با spread، depth، latency و fee تاریخی | replay واقع‌گرایانه و sensitivity؛ بدون ارسال سفارش |

## ۱۱.۶) درس‌های ۵۵ تا ۶۳ — حاکمیت داده و پذیرش

| درس | قابلیت اجرایی و ورودی ضروری | آزمون پذیرش |
|---|---|---|
| ۵۵ DATA_ACQUISITION, POINT_IN_TIME_GOVERNANCE_AND_HISTORICAL_UNIVERSE_RECONSTRUCTION | دریافت داده و بازسازی universe شامل delisted با snapshot تاریخی | بازسازی snapshot گذشته و survivorship audit |
| ۵۶ CROSS_EXCHANGE_IDENTITY_VENUE_MAPPING_AND_ASSET_LINEAGE | هویت پایدار asset/instrument، venue، pair، quote و migrations | collision، symbol reuse و venue mismatch |
| ۵۷ NEWS_AND_EVENT_DATA_POINT_IN_TIME_INTEGRITY | news/event با published_at، ingested_at، available_at و revisions | leakage tests و replay در زمان تصمیم |
| ۵۸ ON_CHAIN_DATA_PROVENANCE_AND_POINT_IN_TIME_METRICS | on-chain با chain، block height، provider و زمان دسترسی | بازسازی تاریخی و اختلاف provider |
| ۵۹ DERIVATIVES_MARKET_DATA_PROVENANCE_AND_FUNDING_OPEN_INTEREST_LIQUIDATIONS | funding/OI/liquidations با تفکیک venue و contract | واحد/قرارداد، هم‌زمانی و missingness |
| ۶۰ ORDER_BOOK_AND_TRADE_MICROSTRUCTURE_DATA_PROVENANCE | L2/L3 و trades با sequence، venue و timestamp | gap/sequence integrity و replay |
| ۶۱ EXECUTION_COST_AND_MARKET_IMPACT_MODEL_VALIDATION | اعتبارسنجی fee/spread/depth/impact در outcome خالص | خطای هزینه، stress test و مقایسه با fills مجاز |
| ۶۲ DATA_QUALITY_GOVERNANCE_AND_CROSS_BRAIN_ACCEPTANCE_TESTING | schema، freshness، coverage، lineage و dependency gates | fail-closed، compatibility و fault injection |
| ۶۳ STORM_GENESIS_FINAL_SYSTEM_BLUEPRINT_AND_COMPLETION_GATES | orchestrator ارزیابی مستقل، audit و انتشار کنترل‌شده | Gateهای R0–R8، reproducibility و rollback |

## ۱۱.۷) معماری اجرایی به‌جای ۶۳ مدل پراکنده
- خانواده A: Historical memory و market structure — درس‌های ۲۱ تا ۲۹.
- خانواده B: Prediction، reliability و drift — درس‌های ۳۰ تا ۳۸.
- خانواده C: Cycle، asset lifecycle و external context — درس‌های ۳۹ تا ۴۶.
- خانواده D: Evidence fusion و candidate review — درس‌های ۴۷ تا ۴۹.
- خانواده E: Risk context و simulation — درس‌های ۵۰ تا ۵۴.
- خانواده F: Point-in-time data و identity — درس‌های ۵۵ تا ۶۰.
- خانواده G: Cost، quality و acceptance governance — درس‌های ۶۱ تا ۶۳.
- خانواده H: بازیابی درس‌های ۱ تا ۲۰؛ فعلاً مسدود.

این‌ها هفت خانواده قابلیت به‌علاوه مسیر بازیابی هستند، نه هشت مدل مجزا. برخی خروجی‌ها قانون قطعی، برخی pipeline داده، برخی مدل آماری و برخی ابزار ممیزی‌اند. ۱۳ ویژگی پایه بدون تغییر می‌ماند؛ ویژگی‌های توسعه‌یافته باید contract و نسخه مستقل داشته باشند.

## ۱۱.۸) ترتیب ساخت مبتنی بر وابستگی
A) قرارداد request/response نسخه‌دار، snapshot تغییرناپذیر Radar، identity، fail-closed، timeout isolation و SHADOW_ONLY.
B) آمادگی داده: provenance، point-in-time، asset lineage، historical universe، freshness و quality gates.
C) قابلیت‌های پایه: بازتولید ۱۳ ویژگی، event labels، حافظه تاریخی، ساختار و رژیم؛ هر توسعه در schema جدا.
D) اعتبارسنجی: baseline، walk-forward، purge/embargo، drift، calibration و subgroup OOS.
E) reviewer sidecar: fusion، verdict سه‌حالته، API مستقل و نمایش UI جانبی.
F) پذیرش: shadow replay، fault injection، audit manifest، rollback و اثبات عدم‌تغییر Radar.

## ۱۱.۹) وضعیت واقعی هنگام ثبت
- درس‌های ۲۱ تا ۶۳: LEARNED؛ نگاشت این سند SPECIFIED_DRAFT است، نه مشخصات نهایی.
- درس‌های ۱ تا ۲۰: HISTORY_RECOVERY_REQUIRED.
- پیاده‌سازی و اعتبارسنجی هر قابلیت فقط با commit کد، تست و گزارش OOS قابل اعلام است.
- ۳۰ تست محدود ممیزی قبلی، پذیرش این ماتریس یا آموزش روی دیتابیس واقعی را ثابت نمی‌کند.
- score_1_10 تا تعریف outcome خالص، calibration و OOS مستقل باید null بماند؛ verdict نامطمئن باید UNKNOWN/INSUFFICIENT_DATA باشد.

## ۱۱.۱۰) گام بعد
۱) بازیابی متن دقیق درس‌های ۱ تا ۲۰ از تاریخچه؛ ۲) تبدیل SPECIFIED_DRAFT به قراردادهای schema و dependency graph؛ ۳) انتخاب اولین patch بر اساس وابستگی؛ ۴) پیاده‌سازی کوچک و مستقل؛ ۵) تست و regression؛ ۶) ثبت commit و verification. هیچ patchی نباید وارد منطق کشف یا رتبه‌بندی Radar شود.


---

## ۱۱.۱۱) نتیجه بازیابی تاریخچه درس‌های ۱ تا ۲۰ — 2026-11-28
جست‌وجوی مکالمات قبلی انجام شد. نتیجه مهم این است که در تاریخچه قابل بازیابی، **متن یا محتوای ۲۰ درس آموزشی اول پیدا نشد**؛ چند گفتگوی مقدماتی صریحاً می‌گویند آموزش مدل هنوز شروع نشده و داده خام/سورس لازم در آن مقطع در دسترس نبوده است. بنابراین این مورد صرفاً نقص آرشیو نیست و نباید با ساختن عنوان یا محتوای فرضی پُر شود.

موارد مقدماتی واقعی که در تاریخچه پیدا شد، اما نباید به‌عنوان درس‌های ۱ تا ۲۰ جا زده شود:
- ایده ساخت دیتابیس تاریخی و استفاده از Top 100 هر مقطع تاریخی برای کاهش survivorship bias.
- پیشنهاد اولیه آرشیو رتبه‌بندی تاریخی از ۲۰۱۸؛ این پیشنهاد قدیمی است و به‌تنهایی نیاز فعلی پوشش تاریخی از ۲۰۱۵ به بعد را برآورده نمی‌کند.
- پیشنهاد اولیه OHLCV روزانه با سقف ۵۰۰۰ کندل برای هر نماد.
- پیشنهاد حذف/تفکیک برخی استیبل‌کوین‌ها، دارایی‌های wrapped و توکن‌های صرافی از بعضی تحلیل‌ها؛ این قواعد باید با taxonomy و هدف پژوهش دقیق شوند و نباید کورکورانه روی همه مدل‌ها اعمال شوند.
- مسیرهای پیشنهادی اولیه برای تاریخچه، مدل و موتور یادگیری؛ این‌ها پیشنهاد معماری بودند، نه اثبات وجود پیاده‌سازی.

تصمیم اصلاحی:
1. درس‌های ۱ تا ۲۰ فعلاً «آموزش تأییدشده» محسوب نمی‌شوند.
2. شماره‌های ۱ تا ۲۰ به‌صورت ساختگی پر نمی‌شوند و عنوان جعلی برای آن‌ها ساخته نخواهد شد.
3. مطالب مقدماتی بالا در یک بخش پیش‌نیاز/تصمیم‌های اولیه نگهداری می‌شوند، نه به‌عنوان curriculum درس‌به‌درس.
4. برنامه ۶۳‌درسی ثبت‌شده در آرشیو، از نظر شواهد موجود فقط برای درس‌های ۲۱ تا ۶۳ قابل ردیابی است؛ ادعای اینکه هر ۶۳ درس به‌طور کامل در گفتگو آموزش داده شده‌اند، با شواهد فعلی قابل اثبات نیست.
5. برای بستن این شکاف، باید یا محتوای واقعی درس‌های ۱ تا ۲۰ از منبع دیگری ارائه/بازیابی شود، یا دوره به‌صورت شفاف با ۴۳ درس مستند و یک بخش مقدماتیِ بدون شماره بازتعریف شود. تا آن زمان وضعیت کل دوره «آموزش ۶۳ درس تأیید نشده» باقی می‌ماند.

این اصلاحیه عمداً ادعاهای قبلی درباره تکمیل قطعی هر ۶۳ درس را محدود می‌کند تا آرشیو آموزشی قابل اعتماد بماند.


---

# ۱۲) قرارداد فنی Reviewer Sidecar — SPECIFICATION DRAFT v0.1
تاریخ: ۲۰۲۶-۱۱-۲۸ | هدف سازگاری: V23.0.334 | اجرا: SHADOW_ONLY
این بخش، ماتریس را به قرارداد قابل‌پیاده‌سازی نزدیک می‌کند. هنوز کد اجرایی نیست و تا بررسی سورس و تست قراردادی، نسخه نهایی API محسوب نمی‌شود.

## ۱۲.۱) اصول غیرقابل‌نقض
1. Radar تنها مالک کشف، عضویت، حذف، ترتیب و امتیاز candidateها است.
2. Reviewer فقط snapshot دریافتی را می‌خواند و یک نتیجه جانبی به همان شناسه candidate برمی‌گرداند.
3. Reviewer حق فراخوانی تابع mutation رادار، تغییر score، تغییر tier، تغییر profit_focus_rank یا تغییر candidate list را ندارد.
4. شکست، timeout، داده ناقص یا ناسازگاری identity نباید باعث توقف یا تغییر خروجی Radar شود.
5. هیچ سفارش، سیگنال اجرایی یا تغییر سرمایه‌ای مجاز نیست.
6. هر review باید قابل بازتولید باشد: request ID، candidate ID، زمان‌ها، نسخه داده، نسخه مدل، نسخه policy و evidence references ثبت شوند.

## ۱۲.۲) قرارداد درخواست — فیلدهای لازم

| فیلد | الزام | توضیح |
|---|---|---|
| schema_version | اجباری | نسخه قرارداد درخواست |
| request_id | اجباری | شناسه یکتای درخواست برای idempotency |
| candidate_id | اجباری | شناسه پایدار همان candidate در Radar؛ symbol جایگزین آن نیست |
| symbol | اجباری برای نمایش | نام نمایشی بازار؛ به‌تنهایی هویت asset نیست |
| asset_identity | اجباری برای review معتبر | شناسه canonical، chain/contract در صورت کاربرد، lineage |
| instrument | اجباری | venue، market_type، base، quote، pair و نوع قرارداد |
| direction | اجباری | جهت candidate ورودی؛ reviewer حق بازنویسی آن را ندارد |
| radar_snapshot_id | اجباری | شناسه snapshot تغییرناپذیر رادار |
| radar_observed_at | اجباری | زمان مشاهده candidate توسط Radar |
| decision_time | اجباری | آخرین زمان مجاز برای استفاده از داده |
| requested_at | اجباری | زمان درخواست ارزیابی |
| timeframe | اجباری | تایم‌فریم شواهد |
| horizon | اجباری | افق ارزیابی؛ باید از فهرست افق‌های پشتیبانی‌شده باشد |
| data_refs | اجباری | ارجاع به snapshot داده و provenance، نه فقط symbol |
| feature_contracts | اجباری | نام/نسخه قرارداد ویژگی‌های قابل استفاده |
| radar_fields | read-only | فیلدهای لازم برای نمایش و invariant audit؛ صرفاً snapshot |

قواعد زمانی: event_time، published_at، ingested_at و available_at مستقل نگهداری می‌شوند. فقط داده‌ای مجاز است که available_at آن از decision_time جلوتر نباشد. کندل باز یا ناقص نباید به‌عنوان کندل بسته وارد ویژگی شود.

## ۱۲.۳) قرارداد پاسخ — فیلدهای لازم

| فیلد | الزام | قاعده |
|---|---|---|
| schema_version | اجباری | نسخه پاسخ |
| request_id / candidate_id | اجباری | باید دقیقاً با درخواست منطبق باشد |
| reviewer_status | اجباری | COMPLETE، INSUFFICIENT_DATA یا ERROR |
| decision | اجباری | APPROVE، REJECT یا UNKNOWN |
| score_1_10 | nullable | تا عبور calibration/OOS همیشه null |
| confidence | nullable | احتمال/اطمینان کالیبره‌شده؛ مستقل از score |
| evidence_coverage | nullable | میزان پوشش شواهد؛ confidence نیست |
| data_quality | اجباری | وضعیت کیفیت و freshness داده |
| horizon | اجباری | افق بررسی‌شده |
| reason_codes | اجباری | کدهای ماشین‌خوان علت تصمیم/عدم تصمیم |
| evidence_refs | اجباری | منابع و بازه زمانی شواهد |
| model_version | اجباری | نسخه مدل یا مجموعه قواعد |
| calibration_version | nullable | فقط اگر calibration معتبر وجود دارد |
| data_snapshot_version | اجباری | نسخه snapshot داده |
| policy_version | اجباری | نسخه قواعد verdict |
| evaluated_at | اجباری | زمان پایان ارزیابی |
| expires_at | nullable | زمان انقضای نتیجه در صورت تعریف سیاست |
| execution_mode | اجباری | همیشه SHADOW_ONLY |

## ۱۲.۴) سیاست verdict و امتیاز
- APPROVE: فقط وقتی شواهد کافی، کیفیت داده قابل قبول، جهت و افق منطبق و policy معتبر باشد.
- REJECT: فقط وقتی blocker معتبر و تعریف‌شده وجود داشته باشد؛ نبود داده به‌تنهایی دلیل رد نیست.
- UNKNOWN: وقتی شواهد ناکافی، متعارض، stale، خارج از دامنه یا identity نامطمئن باشد.
- reviewer_status=INSUFFICIENT_DATA باید decision=UNKNOWN و score_1_10=null داشته باشد.
- reviewer_status=ERROR نیز نباید به REJECT تبدیل شود؛ نتیجه قابل نمایش UNKNOWN/در انتظار بررسی است.
- score_1_10 تا زمانی که outcome خالص (پس از هزینه)، افق، calibration، validation/test زمانی مستقل و score mapping versioned تعریف و قبول نشده‌اند، null باقی می‌ماند.
- confidence، evidence_coverage و data_quality سه مفهوم جدا هستند و نباید در یک عدد ادغام شوند.
- جهت candidate و افق آن باید در label و ارزیابی حفظ شود؛ مدل جهت مخالف نباید تأیید تلقی شود.

## ۱۲.۵) Reason codeهای اولیه
این فهرست قرارداد پیشنهادی است و پیش از پیاده‌سازی باید با taxonomy موجود پروژه تطبیق داده شود:
- IDENTITY_UNRESOLVED
- VENUE_OR_QUOTE_MISMATCH
- DATA_STALE
- DATA_GAP
- INSUFFICIENT_HISTORY
- INSUFFICIENT_LIQUIDITY
- SPREAD_OR_IMPACT_BLOCKER
- EVENT_CONFLICT
- MODEL_OUT_OF_DOMAIN
- REGIME_UNCERTAIN
- CALIBRATION_UNAVAILABLE
- EVIDENCE_CONFLICT
- DIRECTION_MISMATCH
- REVIEW_TIMEOUT
- REVIEW_INTERNAL_ERROR
- SHADOW_ONLY

کدها باید machine-readable و پایدار باشند؛ توضیح انسانی در فیلد جداگانه ارائه می‌شود. هیچ reason code نباید بدون evidence reference یا منبع سیاست تعریف‌شده تولید شود.

## ۱۲.۶) مرز خطا و ایزوله‌سازی
- درخواست با schema نامعتبر: رد فقط همان درخواست؛ Radar untouched.
- candidate با identity نامعتبر: UNKNOWN و IDENTITY_UNRESOLVED.
- داده ناقص/قدیمی: UNKNOWN و reason code مناسب.
- timeout یا crash سرویس Reviewer: Radar پاسخ اصلی خود را بدون انتظار برای Reviewer برمی‌گرداند.
- پاسخ دیررس: فقط اگر request_id و snapshot هنوز معتبرند ذخیره می‌شود؛ پاسخ قدیمی نباید review جدیدتر را overwrite کند.
- retry باید idempotent باشد.
- cache باید با candidate_id + snapshot_id + horizon + model/policy version کلید بخورد؛ symbol به‌تنهایی کافی نیست.
- هیچ exception یا network call از Reviewer نباید داخل مسیر critical اجرای scan_once قرار گیرد.

## ۱۲.۷) تست‌های قراردادی اجباری پیش از اتصال
1. Schema validation برای request و response.
2. Identity collision: دو دارایی با symbol مشابه نباید ادغام شوند.
3. Point-in-time: هر داده با available_at > decision_time باید رد شود.
4. Open candle: کندل ناقص نباید به feature builder برسد.
5. Missing data: UNKNOWN/null score، نه عدد حدسی.
6. Direction/horizon mismatch: نباید APPROVE صادر شود.
7. Timeout/crash: پاسخ Radar بدون تغییر و بدون تأخیر وابسته به Reviewer.
8. Duplicate/retry: idempotency و عدم overwrite پاسخ جدید با قدیمی.
9. Calibration absent: score_1_10 حتماً null.
10. SHADOW_ONLY: نبود مسیر سفارش/اجرای معامله.
11. Radar invariant: candidate IDs، ترتیب، تعداد، score، phase، verified و profit_focus_rank قبل و بعد byte-for-byte یا بر اساس snapshot canonical برابر بمانند.
12. Fault injection: خطای هر brain فرعی به UNKNOWN یا evidence ناقص منجر شود، نه crash کل Radar.
13. Audit replay: یک request با همان snapshot و نسخه‌ها نتیجه قابل بازتولید بدهد.

## ۱۲.۸) شرط تبدیل این پیش‌نویس به SPECIFIED
- بررسی کامل کد V23.0.334 و ساختار واقعی candidate.
- تطبیق نام فیلدها با schema فعلی، بدون تغییر رفتار Radar.
- تعریف stable candidate ID و asset identity با lineage.
- تعیین قراردادهای feature builder و data snapshot.
- نوشتن schema machine-readable و تست‌های قرارداد.
- ثبت dependency graph و مالکیت هر فیلد.
تا پیش از این موارد، وضعیت این سند SPECIFICATION_DRAFT است و نباید به‌عنوان API آماده یا کد موجود معرفی شود.


---

# ۱۳) تطبیق قرارداد با سورس واقعی V23.0.334 — ممیزی فیلدها و مرز اتصال
تاریخ: ۲۰۲۶-۱۱-۲۸
فایل منبع بررسی‌شده: TradingSignalAIPro_V23.0.334_STORM_GENESIS_DATA_QUALITY (1)(2).zip
File ID در Library: file_0000000048f88210b92d8d75c7735989
SHA-256 تأییدشده: 889261c9f62f8e5e968ef56eede6d016dc2130c7e5e1a8c6187aa117fe67f1e3
محدوده این مرحله: بازخوانی مستقیم backend/scout.py، backend/api.py، frontend/opportunity-radar.js و backend/learning/storm_genesis_model.py از ZIP؛ بدون تغییر سورس.

## ۱۳.۱) قرارداد واقعی candidate در Scout
در backend/scout.py داخل scan_once، candidate به‌صورت دیکشنری ساخته می‌شود. فیلدهای کلیدی مشاهده‌شده:
- هویت/نمایش: symbol، base.
- جهت و وضعیت Scout: direction، phase، verified، fresh.
- امتیاز Scout: score.
- داده بازار: price، change_24h، change_1h، volume_usd، rank.
- شواهد: sources، reasons، features.
- کنترل کیفیت/تعارض: identity_conflict، market_price_candle_conflict، market_price_candle_gap_pct، last_closed_price، last_closed_age_sec، price_dispersion_pct، price_quote_quality.
- ساختار و زمینه: mtf، structure_1h، btc_regime_4h، breakout failure fields.
- جریان: pre_pump_candidate، pre_pump_score، pre_dump_candidate، pre_dump_score، buy/sell pressure و flow persistence.
- lineage تصمیم: decision_provenance.

محدودیت مهم: در candidate فعلی فیلد پایدار و مستقل candidate_id مشاهده نشد؛ همچنین asset_identity کامل شامل canonical asset ID، chain/contract، venue instrument و lineage در خود candidate تضمین نشده است. symbol فعلی غالباً به شکل base + USDT ساخته می‌شود. بنابراین symbol یا base به‌تنهایی برای اتصال پایدار Reviewer کافی نیست. افزودن این شناسه‌ها باید در یک لایه adapter/read-only انجام شود و نباید رفتار انتخاب Scout را تغییر دهد.

## ۱۳.۲) قرارداد واقعی state و API
- scan_once یک state با generated_at (Unix timestamp)، sources، sources_ok، sources_total، online، alerts، watch، early، pre_pump، pre_dump، active_dump و diagnostics می‌سازد.
- GET /api/scout در backend/api.py مستقیماً scout.get_state() را JSON می‌کند.
- POST /api/scout/refresh اجرای refresh را trigger می‌کند و state فعلی را برمی‌گرداند.
- get_state با lock، state فعلی را کپی می‌کند و running/fail_streak/interval_sec را اضافه می‌کند.
- بنابراین Reviewer نباید داخل scan_once یا مسیر تولید candidate فراخوانی blocking داشته باشد. محل اتصال باید sidecar مستقل پس از snapshot باشد؛ اگر endpoint جدید لازم شد، مستقل از GET /api/scout باشد یا فقط پاسخ ترکیبیِ read-only بدهد، بدون mutation state.

## ۱۳.۳) رفتار واقعی UI که باید ثابت بماند
- frontend/opportunity-radar.js رویداد tekar:scout-state را مصرف می‌کند.
- ردیف‌ها از دسته‌های موجود state ساخته و duplicateها با کلید symbol + direction + signalClass حذف می‌شوند.
- sort فعلی از profit_focus_rank و سپس tier/score استفاده می‌کند.
- UI ستون‌هایی برای score فعلی Scout، profit_focus، پوشش شواهد، سناریو، تاریخچه و دلایل دارد.
- امتیاز فعلی item.score امتیاز Scout است و نباید با score_1_10 ارزیاب Genesis اشتباه شود.
- نمایش آینده باید یک فیلد/ستون یا badge مستقل با برچسب Storm Genesis داشته باشد؛ مقدار آن هرگز در comparator، tier، filter، deduplication یا count وارد نمی‌شود.
- invariant باید بر روی ترتیب نهایی rows بعد از منطق فعلی UI نیز بررسی شود؛ فقط مقایسه candidateهای خام کافی نیست.

## ۱۳.۴) رفتار واقعی مدل تاریخی پایه
- ماژول backend/learning/storm_genesis_model.py مدل storm-genesis-historical-v2 را تعریف می‌کند.
- ۱۳ ویژگی پایه در FEATURE_NAMES ثابت‌اند و نباید تغییر کنند.
- predict_shadow ابتدا نسخه artifact و shadow_only را بررسی می‌کند؛ در نبود ویژگی کافی، insufficient_features می‌دهد؛ در حالت موفق، status=shadow_prediction و probabilities کلاس‌های -1/0/1 را برمی‌گرداند.
- خروجی فعلی شامل verdict APPROVE/REJECT، score_1_10 یا confidence کالیبره‌شده نیست.
- مدل در این مرحله فقط یکی از evidence providerهای احتمالی Reviewer است؛ تبدیل احتمال خام به امتیاز ۱ تا ۱۰ ممنوع است.

## ۱۳.۵) اصلاح قرارداد v0.1 بر اساس واقعیت سورس
1. candidate_id باید توسط adapter از ترکیب نسخه‌دار snapshot و شناسه پایدار instrument ساخته شود؛ تا زمانی که asset identity قابل حل نیست، review معتبر انجام نشود.
2. reviewer request باید state snapshot را به‌صورت immutable بگیرد؛ فیلدهای موجود Radar فقط read-only هستند.
3. اگر identity/venue/quote از منابع معتبر قابل تکمیل نیست، decision=UNKNOWN و score_1_10=null.
4. Sidecar output باید با candidate key دقیقاً join شود و نباید state اصلی Scout را بازنویسی کند.
5. UI باید ارزیابی Genesis را از item.score و profit_focus جدا نشان دهد؛ نام ستون موجود امتیاز Scout تغییر معنایی نکند.
6. هیچ endpoint فعلی /api/scout یا /api/scout/refresh نباید وابسته به سلامت Reviewer شود.
7. آزمون regression باید هم candidate membership/order در state و هم rows/order در UI را قبل و بعد مقایسه کند.

## ۱۳.۶) آزمون‌های سورس‌محور تکمیلی
- Snapshot contract: fixture واقعی candidate با فیلدهای بالا parse شود و هیچ فیلد ناشناخته حذف نشود.
- Missing candidate_id: adapter شناسه پایدار تولید نکند مگر asset identity و snapshot قابل اثبات باشند؛ در غیر این صورت review نامشخص.
- Same symbol, different instrument: join اشتباه ممنوع.
- Same candidate, refreshed snapshot: cache نتیجه snapshot قبلی را به snapshot جدید نسبت ندهد.
- UI order: همان ورودی state با Reviewer خاموش/روشن باید دقیقاً همان ترتیب ردیف‌ها را تولید کند.
- Radar API isolation: timeout/exception در Reviewer هیچ تفاوتی در پاسخ GET /api/scout یا زمان تکمیل آن ایجاد نکند.
- Score namespace: item.score، profit_focus.score و storm_genesis_evaluation.score_1_10 در تست‌ها سه مقدار متمایز و بدون overwrite باقی بمانند.

## ۱۳.۷) نتیجه این مرحله
- قرارداد اولیه با سورس واقعی تطبیق داده شد و شکاف candidate_id/asset identity روشن شد.
- مسیر مناسب اتصال، sidecar پس از snapshot است؛ نه درون scan_once.
- API و UI فعلی باید از نظر رفتار و ترتیب کاملاً ثابت بمانند.
- هیچ کد اجرایی تغییر نکرده و هیچ endpoint یا badge جدیدی ساخته نشده است.
- گام بعد: نوشتن schema machine-readable و adapter read-only به‌صورت patch جدا، ابتدا با تست fixture و invariant؛ سپس بررسی و تست روی سورس کامل. 

---

# ۱۴) تکمیل آموزشی پایه: درس‌های ۱ تا ۲۰ — بازسازی آموزشی جدید
تاریخ: ۲۰۲۶-۱۱-۲۸ | هدف: V23.0.334 | حالت: SHADOW_ONLY

## شفافیت بازیابی
متن اصلی درس‌های ۱ تا ۲۰ در تاریخچه قابل‌بازیابی پیدا نشد. بنابراین این ۲۰ درس، بازیابی تاریخی نیستند؛ آن‌ها از این تاریخ به بعد به‌عنوان بازسازی آموزشی جدید و رسمی دوره ثبت می‌شوند. تصمیم‌های مقدماتی تاریخی در بخش ۱۱.۱۱ جدا باقی می‌مانند. هیچ ادعایی درباره آموزش واقعی مدل یا پیاده‌سازی این درس‌ها وجود ندارد.

## درس ۱ — MARKET_STRUCTURE_AND_EXCHANGE_MICROSTRUCTURE
هدف: شناخت venue، instrument، order book، معاملات، bid/ask، spread و liquidity. نماد یکسان در دو صرافی به معنی بازار یکسان نیست؛ last price، mid-price، mark و index price متفاوت‌اند. کندل باید venue و quote مشخص داشته باشد. مثال: افزایش قیمت در یک صرافی با عمق کم ممکن است حرکت پایدار بازار نباشد. قابلیت: snapshot سازگار با venue. آزمون: تشخیص quote/venue mismatch، قیمت stale و اختلاف بازار.

## درس ۲ — OHLCV_CANDLE_SEMANTICS_AND_TIMEFRAMES
هدف: فهم Open/High/Low/Close/Volume و مرز زمانی. کندل باز قطعی نیست؛ حجم base با quote volume فرق دارد؛ gap را نباید با داده ساختگی پر کرد؛ تجمیع تایم‌فریم نیازمند timezone و مرز دقیق است. مثال: شکست روی کندل ۱۵ دقیقه‌ای باز ممکن است قبل از بسته‌شدن محو شود. قابلیت: candle validator/resampler. آزمون: open candle، gap، duplicate و timezone.

## درس ۳ — RETURNS_DRAWDOWN_AND_RISK_DISTRIBUTIONS
هدف: تفاوت قیمت، بازده و ریسک. بازده ساده/لگاریتمی، cumulative return، drawdown، skew، kurtosis و tail risk؛ بازده خالص باید fee، spread، slippage و funding را لحاظ کند. مثال: دو فرصت با سود ناخالص یکسان ممکن است پس از هزینه و drawdown متفاوت باشند. قابلیت: outcome calculator. آزمون: محاسبه دستی و کنترل هزینه.

## درس ۴ — VOLUME_LIQUIDITY_AND_MARKET_QUALITY
هدف: تمایز حجم، turnover، spread، depth و market impact. حجم زیاد به‌تنهایی bullish نیست و می‌تواند ناشی از فروش یا liquidation باشد؛ نقدشوندگی در بحران ناپدید می‌شود. مثال: رشد ۵٪ با حجم کم و spread رو به افزایش شکننده است. قابلیت: liquidity quality assessment. آزمون: coverage، outlier، spread/depth و missingness.

## درس ۵ — TREND_MARKET_STRUCTURE_AND_SWING_POINTS
هدف: تشخیص روند صعودی/نزولی/خنثی با higher high/low و lower high/low. swing فقط پس از تأیید واقعی قابل استفاده است؛ pivot آینده‌نگر ممنوع. تایم‌فریم بالاتر context است، نه تضمین. مثال: حرکت صعودی ۵ دقیقه‌ای می‌تواند اصلاح در روند نزولی ۴ ساعته باشد. قابلیت: structure detector. آزمون: تأخیر تأیید swing و نبود pivot leakage.

## درس ۶ — VOLATILITY_REGIMES_AND_RANGE_EXPANSION
هدف: فهم realized volatility، ATR، range و volatility clustering. فشردگی ممکن است قبل از expansion رخ دهد، اما جهت را تعیین نمی‌کند؛ نوسان بالا هم فرصت و هم ریسک لغزش را بالا می‌برد. مثال: ATR دوبرابر می‌تواند آغاز روند یا آشفتگی باشد. قابلیت: volatility regime classifier. آزمون: پایداری بین دارایی‌ها و دوره‌ها.

## درس ۷ — SUPPORT_RESISTANCE_LIQUIDITY_POOLS
هدف: دیدن سطوح به‌صورت zone نه خط قطعی. سطوح از swing، حجم و واکنش‌های گذشته تخمین زده می‌شوند؛ محل stopها بدون داده مستقیم معلوم نیست؛ sweep با breakout معتبر فرق دارد. مثال: عبور لحظه‌ای از سقف و بسته‌شدن زیر آن شکست ناموفق محتمل است. قابلیت: zone map. آزمون: حساسیت پارامتر و false positive.

## درس ۸ — ORDER_FLOW_BID_ASK_AND_IMBALANCE
هدف: فهم aggressor buy/sell، bid/ask volume، order-book imbalance و cumulative delta. سفارش ثبت‌شده ممکن است لغو شود؛ معامله انجام‌شده با سفارش منتظر یکی نیست؛ داده باید venue-specific باشد. مثال: delta خرید مثبت با قیمت ثابت می‌تواند فرضیه جذب فروش باشد، نه اثبات آن. قابلیت: order-flow evidence provider. آزمون: sequence gaps و replay.

## درس ۹ — DERIVATIVES_FUNDING_OPEN_INTEREST_AND_LIQUIDATIONS
هدف: درک اهرم. Funding هزینه قرارداد دائمی است، نه نرخ بهره اقتصاد؛ OI جهت معامله را نشان نمی‌دهد؛ liquidation اجباری با حجم عادی فرق دارد. مثال: قیمت بالا، OI و funding بسیار مثبت می‌تواند crowding و خطر long squeeze بسازد. قابلیت: derivatives context. آزمون: contract، unit، venue و timestamp.

## درس ۱۰ — BITCOIN_DOMINANCE_BREADTH_AND_MARKET_BETA
هدف: سنجش گستردگی حرکت بازار. BTC dominance، market cap، breadth و بازده نسبی بخش‌ها مکمل‌اند؛ dominance با قیمت BTC یکی نیست؛ همبستگی altcoinها با BTC ثابت نیست. مثال: BTC ثابت و breadth مثبت همراه افت dominance می‌تواند چرخش نسبی سرمایه باشد، نه تضمین رشد همه آلت‌ها. قابلیت: market breadth features. آزمون: universe تاریخی point-in-time.

## درس ۱۱ — ASSET_IDENTITY_UNIVERSE_AND_SURVIVORSHIP_BIAS
هدف: جلوگیری از اشتباه symbol با هویت دارایی. canonical identity، chain/contract، venue instrument و lineage لازم‌اند؛ دارایی delisted، شکست‌خورده و مهاجرت‌کرده باید بماند؛ Top N هر تاریخ باید با اطلاعات همان تاریخ ساخته شود. مثال: بک‌تست فقط با برندگان امروز، آینده‌نگری و survivorship bias دارد. قابلیت: asset registry. آزمون: delisted، migration و symbol reuse.

## درس ۱۲ — HISTORICAL_DATA_PROVENANCE_AND_POINT_IN_TIME
هدف: جداسازی event_time، published_at، ingested_at و available_at. اصلاحات داده نباید به گذشته نشت کنند؛ source، venue، quote، timezone، license و quality حفظ شوند. مثال: مقدار نهایی بازنگری‌شده CPI نباید در زمان انتشار اولیه استفاده شود. قابلیت: point-in-time store. آزمون: replay و رد available_at پس از decision_time.

## درس ۱۳ — EVENT_LABELING_AND_NET_OUTCOME_DEFINITION
هدف: تعریف دقیق هدف پیش‌بینی. label باید asset، جهت، افق، زمان شروع، favorable/adverse excursion و هزینه را مشخص کند؛ افق‌ها مخلوط نشوند؛ نمونه‌های هم‌پوشان مدیریت شوند. مثال: رشد باید به outcome خالص مشخص در ۴ ساعت تبدیل شود. قابلیت: label factory. آزمون: reproducibility و sensitivity.

## درس ۱۴ — FEATURE_ENGINEERING_AND_LEAKAGE_CONTROL
هدف: ساخت ویژگی قابل دسترس در زمان تصمیم. هر feature دارای formula، window، source، units، availability و version است؛ scaling فقط روی train fit می‌شود؛ centered window و کندل باز ممنوع؛ ۱۳ ویژگی پایه Genesis تغییر نمی‌کند. مثال: close نهایی کندل جاری پیش از بسته‌شدن feature مجاز نیست. قابلیت: feature registry/leakage tests. آزمون: future-data injection.

## درس ۱۵ — BASELINES_MODELS_AND_TEMPORAL_SPLITS
هدف: مقایسه مدل پیچیده با baseline. chronological split، purge و embargo لازم‌اند؛ tuning فقط در train/validation و test نهایی دست‌نخورده می‌ماند. مثال: مدلی که از majority/no-change baseline بهتر نیست نباید پذیرفته شود. قابلیت: walk-forward trainer. آزمون: split audit و reproducibility.

## درس ۱۶ — MODEL_METRICS_AND_FAILURE_ANALYSIS
هدف: سنجش کیفیت واقعی. accuracy کافی نیست؛ precision، recall، balanced accuracy، PR-AUC، confusion matrix و subgroup metrics برحسب asset، venue، regime و horizon لازم‌اند. تعداد نمونه و uncertainty گزارش شود. مثال: recall بالا با هشدارهای کاذب بسیار زیاد مفید نیست. قابلیت: evaluation suite. آزمون: confidence intervals و baseline comparison.

## درس ۱۷ — PROBABILITY_CALIBRATION_AND_ABSTENTION
هدف: تمایز probability، confidence، coverage و score. probability خام کالیبره نیست؛ Brier/log-loss/reliability/ECE روی داده مستقل سنجیده شود؛ خارج از دامنه یا evidence conflict باید abstain شود. مثال: خروجی ۰٫۸ باید در گروه مشابه تقریباً ۸۰٪ رخداد داشته باشد. قابلیت: calibration monitor. آزمون: temporal calibration و abstention.

## درس ۱۸ — RISK_CONTEXT_DRAWDOWN_AND_FAILURE_MODES
هدف: جدا کردن کیفیت پیش‌بینی از ریسک تحقق. volatility، gap، liquidity، leverage، counterparty و concentration جدا سنجیده شوند؛ تحلیل سناریو مجوز تخصیص سرمایه یا سفارش نیست. مثال: candidate با احتمال مطلوب اما عمق کم باید هشدار impact بگیرد. قابلیت: risk context analyzer. آزمون: stress test و fail-closed.

## درس ۱۹ — NEWS_MACRO_EVENT_AWARENESS_AND_SOURCE_INTEGRITY
هدف: تبدیل خبر خام به رویداد زمان‌مند. source، URL، published/ingested/available time، entity، کشور، دارایی و اصلاحیه ثبت شوند؛ CPI/PCE/NFP/FOMC، نرخ‌ها، بازده و دلار کانال‌های متفاوت دارند؛ surprise نسبت به consensus و میزان قیمت‌گذاری قبلی مهم است؛ duplicate news یک رویداد مستقل نیست. مثال: کاهش نرخ مورد انتظار ممکن است اثر کمی داشته باشد. قابلیت: event taxonomy/provenance؛ تحلیل عمیق در درس ۶۴. آزمون: timestamp، source quality، deduplication و no-look-ahead.

## درس ۲۰ — EVIDENCE_SYNTHESIS_DECISION_AND_SYSTEM_GOVERNANCE
هدف: تبدیل شواهد به تصمیم قابل توضیح. evidence هم‌بسته دوباره‌شماری نشود؛ تعارض، identity نامطمئن و داده ناکافی به UNKNOWN برسند؛ verdict سه‌حالته با reason code، evidence refs، horizon و نسخه‌ها ثبت شود. Reviewer sidecar است و Radar را تغییر نمی‌دهد. مثال: خبر مثبت همراه ساختار منفی و نقدشوندگی ضعیف می‌تواند UNKNOWN بسازد. قابلیت: evidence ledger. آزمون: conflict، missing brain، timeout و Radar invariants.

## نقشه وابستگی
درس‌های ۱–۴ مشاهده بازار؛ ۵–۱۰ ساختار و زمینه؛ ۱۱–۱۲ هویت و زمان داده؛ ۱۳–۱۶ برچسب و مدل؛ ۱۷–۱۸ احتمال و ریسک؛ ۱۹ رویداد؛ ۲۰ حاکمیت شواهد. این پایه برای درس‌های ۲۱–۶۳ است.

وضعیت: درس‌های ۱–۲۰ از این تاریخ RECONSTRUCTED_AND_TAUGHT هستند، نه HISTORICALLY_RECOVERED. آموزش مفهومی به معنی IMPLEMENTED یا VALIDATED نیست.

---

# ۱۵) درس تکمیلی ۶۴ — NEWS_MACRO_CAUSALITY_AND_CROSS_ASSET_TRANSMISSION_BRAIN
تاریخ: ۲۰۲۶-۱۱-۲۸ | وضعیت: آموزش مفهومی و specification draft | اجرا: SHADOW_ONLY

## ۱۵.۱ هدف
Storm باید بفهمد خبر چه اتفاقی را گزارش می‌کند، چه چیزی نسبت به انتظار بازار غافلگیرکننده است، از چه کانال‌هایی بر دارایی‌ها اثر می‌گذارد، اثر واقعی در چند افق چه بوده و چه زمانی باید UNKNOWN بدهد. تیتر مثبت/منفی به‌تنهایی تحلیل نیست. خبر شوک اطلاعاتی است؛ قیمت از مسیر انتظارات، نرخ واقعی، دلار، نقدینگی، ریسک‌پذیری و موقعیت‌گیری واکنش می‌دهد.

## ۱۵.۲ زنجیره انتقال سیاست پولی
تصمیم و بیانیه FOMC ← انتظارات نرخ کوتاه‌مدت ← بازده اسمی/واقعی اوراق ← دلار و شرایط مالی ← هزینه فرصت و appetite ریسک ← جریان سرمایه و قیمت دارایی‌ها. این انتقال با تأخیر است و نرخ سیاستی تنها عامل شرایط مالی نیست.

## ۱۵.۳ افزایش نرخ بهره
سناریوی پایه hawkish: بازده واقعی و احتمالاً دلار بالا می‌رود؛ هزینه فرصت نگهداری طلا بیشتر می‌شود؛ شرایط مالی سخت‌تر و دارایی‌های پرریسک/BTC ممکن است تحت فشار قرار گیرند؛ هزینه اهرم و خطر squeeze افزایش می‌یابد.
استثناها: اگر افزایش کاملاً قیمت‌گذاری شده باشد واکنش ممکن است کم باشد؛ اگر کمتر از انتظار باشد ممکن است dovish تعبیر شود؛ اگر تورم/بحران ارزی علت افزایش باشد تقاضای پوشش ریسک می‌تواند طلا را حمایت کند. پس «افزایش نرخ = افت قطعی طلا و BTC» قانون نیست.

## ۱۵.۴ کاهش نرخ بهره
سناریوی پایه dovish: نرخ‌ها و احتمالاً real yields پایین می‌آیند؛ دلار ممکن است ضعیف شود؛ هزینه فرصت طلا کاهش می‌یابد؛ شرایط مالی آسان‌تر می‌تواند به BTC کمک کند.
استثنا: کاهش به علت رکود یا بحران ممکن است ابتدا risk-off ایجاد کند؛ طلا از تقاضای پناهگاه امن حمایت شود ولی BTC همراه دارایی‌های پرریسک افت کند؛ سپس با غالب شدن نقدینگی/انتظارات انبساطی مسیر تغییر کند. پس «کاهش نرخ = رشد قطعی» ممنوع است.

## ۱۵.۵ اقدام در برابر انتظار و guidance
چهار مقدار مستقل ثبت شود: expected_action، actual_action، policy_surprise و guidance_surprise. بازار به تفاوت اقدام واقعی و انتظار واکنش نشان می‌دهد. کاهش ۲۵bp مطابق انتظار surprise اقدام نزدیک صفر دارد؛ guidance می‌تواند مهم‌تر باشد. ثابت نگه‌داشتن نرخ با پیام hawkish می‌تواند tightening surprise باشد. افزایش نرخ همراه با guidance نرم‌تر، دو پیام متعارض دارد و باید جدا تحلیل شود.

## ۱۵.۶ جدول سناریوهای خبری
- CPI/PCE بالاتر از انتظار: مسیر نرخ/real yields/USD ممکن است بالا رود؛ فشار بالقوه بر طلا و risk assets. استثنا: خبر قبلاً قیمت‌گذاری شده باشد.
- CPI/PCE پایین‌تر: احتمال کاهش نرخ و حمایت بالقوه طلا/BTC؛ اگر افت از فروپاشی تقاضا باشد BTC می‌تواند risk-off شود.
- NFP و دستمزد قوی: احتمال سیاست سخت‌تر؛ اثر وابسته به کیفیت اشتغال و دستمزد.
- بیکاری جهشی: نگرانی رکود؛ طلا ممکن است حمایت شود، BTC واکنش دو مرحله‌ای داشته باشد.
- FOMC hawkish hold: مسیر نرخ بالاتر برای مدت بیشتر؛ اثر بالقوه منفی بر دارایی حساس به نرخ.
- FOMC dovish hold: حمایت انتظاراتی؛ ولی نگرانی رکود می‌تواند risk-off را غالب کند.
- QT سریع‌تر: فشار بالقوه نقدینگی؛ اثر با تأخیر و وابسته به شرایط مالی.
- QE/تسهیلات: نقدینگی و stress ممکن است بهبود یابد؛ فروش اجباری اولیه در بحران ممکن است.
- real yield بالاتر: معمولاً هزینه فرصت طلا را بالا می‌برد.
- دلار قوی: می‌تواند بر طلا و دارایی جهانی فشار بیاورد؛ رابطه ثابت و کامل نیست.
- جنگ/تنش ژئوپلیتیک: طلا ممکن است تقاضای پناهگاه بگیرد؛ BTC می‌تواند risk asset یا دارایی جایگزین تلقی شود.
- بحران بانکی: طلا ممکن است از ریسک طرف مقابل منتفع شود؛ BTC ممکن است ابتدا فروخته شود و بعداً از روایت استقلال پولی حمایت بگیرد.
- ETF inflow/outflow: جریان تقاضای دارایی مربوط؛ باید با قیمت، حجم و basis بررسی شود.
- هک صرافی/پل: ریسک counterparty و contagion برای دارایی/اکوسیستم مرتبط.
- unlock توکن: عرضه بالقوه؛ unlock مساوی فروش قطعی نیست.
- قانون‌گذاری/حکم: اثر وابسته به متن، حوزه قضایی و دارایی/venue.
- ارتقای شبکه یا اختلال: اثر وابسته به utility، uptime، fee و میزان قیمت‌گذاری قبلی.
این‌ها priorهای شرطی‌اند، نه برچسب قطعی.

## ۱۵.۷ رابطه طلا و بیت‌کوین
داده‌های rolling بررسی‌شده برای ۲۷ نوامبر ۲۰۲۶ در یک منبع، همبستگی بازده روزانه BTC و طلا را حدود ۰٫۵۰ در ۳۰ روز، ۰٫۴۷ در ۹۰ روز و ۰٫۳۹ در ۳۶۵ روز گزارش می‌کنند؛ منبع مستقل دیگری برای ۹۰ روز حدود ۰٫۴۸ گزارش می‌کند. بنابراین هم‌حرکتی مثبت اخیر قابل مشاهده است، اما رابطه همیشگی یا علیت ثابت اثبات نشده است.
Storm باید correlation را از بازده‌ها، نه سطح قیمت، در پنجره‌های ۳۰/۹۰/۲۵۰/۳۶۵ روزه محاسبه کند؛ داده‌های ۲۴/۷ BTC با ساعات بسته‌شدن طلا هم‌تراز شوند؛ Pearson/Spearman، beta و regime جدا گزارش شوند. PAXG/XAUT توکن طلا هستند و با COMEX futures یا spot benchmark یکی نیستند. فرضیه: در برخی رژیم‌ها BTC و طلا هر دو hedge کاهش ارزش پول‌اند؛ در رژیم‌های دیگر BTC مانند دارایی پرریسک و طلا مانند پناهگاه امن رفتار می‌کند. همبستگی مثبت به معنی علت مشترک یا تضمین هم‌جهتی آینده نیست.

## ۱۵.۸ ساختار رکورد خبر
برای هر رویداد: event_id، canonical_event_id، source، source_url، source_tier، source_reliability، published_at، ingested_at، available_at، updated_at، event_type، entities، countries، assets، expected_value، actual_value، prior_value، revision، consensus_source، policy_surprise، guidance_surprise، novelty، duplicate_cluster، correction_status، extraction_confidence، regime_at_event و data_snapshot_id.
برای داده زمان‌بندی‌شده، consensus باید قبل از انتشار snapshot شود. consensus اصلاح‌شده بعد از رویداد نباید به گذشته نشت کند. بدون consensus معتبر، surprise محاسبه نمی‌شود.

## ۱۵.۹ مدل اثر بین‌بازاری
پنجره‌ها: ۰–۱۵ دقیقه (فقط با داده intraday مناسب)، ۱ ساعت، ۴ ساعت، ۱ روز، ۳ روز و در صورت پوشش معتبر ۱–۴ هفته. برای BTC، طلا، DXY، real yields، equities و بخش‌های کریپتو جداگانه محاسبه شود: abnormal return، volatility، spread، volume، depth، funding، lead/lag، تأخیر واکنش و confidence.
روش: event study از پیش تعریف‌شده، benchmark مناسب، matched events، regime matching، walk-forward، purge/embargo، ablation و ثبت رویدادهای بی‌اثر. بدون طراحی کنترل confounder ادعای علیت ممنوع است.

## ۱۵.۱۰ خروجی provider خبر برای Storm
news_macro_context شامل event_risk_state (NONE/UPCOMING/JUST_RELEASED/ACTIVE_REPRICING/STALE/UNKNOWN)، event_type، surprise_direction، affected_assets، transmission_channels، observed_cross_asset_response، historical_analogs، confidence، evidence_refs و available_at باشد. این provider verdict مستقل نمی‌سازد و فقط evidence به fusion می‌دهد.

## ۱۵.۱۱ اتصال به خبرخوان فعلی V23.0.334 — بررسی مستقیم سورس
در ZIP سورس موجود، backend/news.py و endpoint GET /api/news/impact در backend/api.py مشاهده شد. ماژول فعلی RSS از CoinDesk و Cointelegraph، Fear & Greed و رویدادهای پراثر تقویم اقتصادی USD را می‌خواند؛ تیتر فارسی می‌کند و برای رویداد مهم USD در ۳۰ دقیقه آینده هشدار می‌سازد. کد صریحاً RSS headline را informational می‌داند و sentiment inference خودکار را انجام نمی‌دهد؛ sentiment فعلی neutral/not_available است.
تصمیم معماری: Storm باید از همین collector/provider موجود استفاده کند و یک لایه تحلیلی news_macro_impact بسازد؛ خبرخوان موازی نسازد. داده فعلی actual/consensus/revision و provenance کامل را تضمین نمی‌کند؛ تا تکمیل آن‌ها surprise/impact معتبر ساخته نشود و UNKNOWN بماند. endpoint و هشدار موجود نباید تغییر رفتار دهند.

## ۱۵.۱۲ معیار پذیرش
۱) deduplicate خبرهای تکراری؛ ۲) جداسازی زمان انتشار/دریافت/دسترسی؛ ۳) منع future leakage؛ ۴) freeze کردن consensus پیش از رویداد؛ ۵) تفکیک action از guidance؛ ۶) طبقه‌بندی hawkish/dovish بر مبنای surprise و context، نه واژه تیتر؛ ۷) تحلیل مستقل BTC، طلا، دلار، real yields و equities؛ ۸) correlation چندپنجره‌ای با alignment درست؛ ۹) منع ادعای علیت بدون شواهد؛ ۱۰) UNKNOWN در داده ناکافی؛ ۱۱) عدم تغییر Radar و عدم سفارش؛ ۱۲) event replay و OOS قبل از مصرف تصمیمی.

## ۱۵.۱۳ وضعیت آموزشی
Curriculum اکنون ۶۴ درس مستند دارد: درس‌های ۱–۲۰ بازسازی آموزشی جدید؛ ۲۱–۶۳ مطابق آرشیو قبلی؛ درس ۶۴ جدید. این عدد به معنی ۶۴ مدل پیاده‌سازی‌شده یا آموزش‌دیده نیست. همه‌چیز SHADOW_ONLY باقی می‌ماند.

## منابع تحقیق درس ۶۴
- Federal Reserve Education، سازوکار dual mandate و انتقال نرخ به شرایط مالی: https://www.federalreserveeducation.org/teaching-resources/economics/monetary-policy-the-federal-reserve/the-fed-and-the-dual-mandate
- Federal Reserve Bank of New York، Monetary Policy Implementation: https://www.newyorkfed.org/markets/domestic-market-operations/monetary-policy-implementation
- World Gold Council، Gold Mid-Year Outlook 2026: https://www.gold.org/goldhub/research/gold-mid-year-outlook-2026
- IMF، Gold in Central Bank Reserves (2026): https://www.elibrary.imf.org/view/journals/068/2026/007/article-A001-en.xml
- Research on monetary policy shocks and Bitcoin prices: https://www.sciencedirect.com/science/article/abs/pii/S027553192200099X
- Rolling BTC/Gold correlation data (27 Nov 2026): https://blackalmanak.com/bitcoin/correlation-to-gold/
- Independent cross-asset correlation table (27 Nov 2026): https://www.xauusdglobal.com/tools/gold-correlations/


## درس ۶۴ — بخش دوم: مطالعه رویدادهای تاریخی فدرال رزرو و واکنش چنددارایی

### اصل آموزشی
کاهش نرخ بهره به‌تنهایی سیگنال خرید نیست. تصمیم باید نسبت به انتظارات بازار سنجیده شود و واکنش بازار در رژیم نقدینگی و ریسک همان زمان تحلیل شود. بیانیه FOMC و کنفرانس رئیس فدرال رزرو دو رویداد اطلاعاتی مجزا هستند.

### مطالعات موردی
1. **۳ مارس ۲۰۲۰:** کاهش اضطراری ۵۰ واحد پایه؛ گزارش Reuters از رشد حدود ۳٪ طلا، افت دلار و بازده ۱۰ساله زیر ۱٪ خبر داد؛ گزارش CoinDesk از افت حدود ۲٫۲٪ بیت‌کوین پس از اعلام خبر نوشت. داده ساعتی تاریخی Clometrix افت حدود ۰٫۱۶٪ BTC در ۲۴ ساعت و افت عمیق‌تر در روزهای بعد را گزارش می‌کند. هم‌زمانی بحران کرونا و شوک نقدینگی مانع انتساب علّی حرکت به تصمیم Fed است.
2. **۱۵ مارس ۲۰۲۰:** داده ساعتی Binance در Clometrix افت حدود ۵٫۵۵٪ BTC در روز نخست و رشد حدود ۱۴٫۲۰٪ تا روز هفتم و ۳۲٫۳۷٪ تا روز سی‌ام را نسبت به قیمت رویداد گزارش می‌کند. این‌ها توصیف بازده‌اند، نه برآورد علّی.
3. **۱۸ سپتامبر ۲۰۲۴:** کاهش ۵۰ واحد پایه؛ داده Clometrix رشد حدود ۱٫۰۳٪ BTC در یک ساعت بعد را گزارش می‌کند. گزارش Reuters می‌گوید دلار ابتدا افت کرد و پس از کنفرانس پاول بخشی از افت را جبران کرد؛ بنابراین بیانیه و کنفرانس باید timestamp/event جدا داشته باشند.

### طراحی اجرایی پیشنهادی برای Storm
برای هر رویداد این فیلدها جدا ثبت شوند: event_id, event_type, scheduled_at, published_at, available_at, expected_action, actual_action, policy_surprise, guidance_surprise, pre_event_regime, liquidity_stress, risk_sentiment, asset_returns_15m_1h_4h_1d_3d, volatility_change, volume_change, spread_change, evidence_refs, confounders, confidence.

### قانون جلوگیری از خطا
- خبر و واکنش قیمت را یکی نکن؛ واکنش پس از انتشار اندازه‌گیری شود.
- واکنش اولیه، واکنش پس از کنفرانس و بازده چندروزه جدا باشند.
- رویدادهای ۲۰۲۰ به علت شوک کرونا و بحران نقدینگی نباید بدون کنترل confounder با چرخه‌های عادی نرخ بهره ادغام شوند.
- هم‌زمانی، علیت نیست؛ داده‌های توصیفی Clometrix به‌تنهایی برای آموزش رابطه علّی کافی نیستند.
- این بخش آموزش مفهومی و specification است؛ هنوز کد، دیتاست event-study یا مدل آموزش‌دیده‌ای ایجاد نشده است.

### منابع
- Federal Reserve, FOMC Minutes, 15 March 2020: https://www.federalreserve.gov/monetarypolicy/fomcminutes20200315.htm
- Reuters, 3 March 2020 market reaction: https://ng.investing.com/news/stock-market-news/global-marketsstocks-slide-10year-treasury-at-record-low-after-feds-rate-cut-145906
- CoinDesk, 3 March 2020 Bitcoin reaction: https://www.coindesk.com/markets/2020/03/03/bitcoin-drops-2-following-feds-first-emergency-rate-cut-since-2008
- Clometrix, BTC around 3 March 2020: https://www.clometrix.com/macro/fed-emergency-cut-2020-03-03
- Clometrix, BTC around 15 March 2020: https://www.clometrix.com/macro/fed-emergency-cut-2020-03-15
- Clometrix, BTC reaction to 18 September 2024: https://www.clometrix.com/data/fomc-meeting/ad3te1u3q577/BTC
- Reuters, dollar reaction to 18 September 2024: https://www.reuters.com/markets/currencies/dollar-catches-footing-ahead-fed-2024-09-18/

## درس ۶۴ — بخش سوم: Event Study Engine، بازده غیرعادی و گروه کنترل

### ۱) بازده غیرعادی
AR_t = R_actual,t - R_expected,t. این مقدار اختلاف بازده واقعی با بازده پیش‌بینی‌شده از رابطه‌ای است که فقط روی داده‌های قبل از رویداد تخمین زده شده است. AR تخمین واکنش غیرعادی است و به‌تنهایی اثبات علیت نیست.

### ۲) مدل بازده مورد انتظار
سه سطح پیشنهادی: (الف) میانگین تاریخی همان ساعت و روزهای مشابه به‌عنوان baseline؛ (ب) market model با شاخص بازار کریپتو؛ (ج) مدل چندعاملی با شاخص broad crypto ex-asset، دلار، طلا و دارایی‌های ریسک. ضرایب فقط در estimation window پیش از رویداد تخمین زده شوند. هنگام تحلیل BTC، شاخص بازار باید تا حد امکان BTC را از خودش حذف کند تا کنترل مکانیکی/درون‌زایی ایجاد نشود. عوامل کلان در مدل باید با توجه به timestamp، کیفیت داده و احتمال هم‌زمانی ارزیابی شوند.

### ۳) پنجره‌های زمانی
- پیش از خبر: [-60m,-5m] برای تشخیص روند قبلی و احتمال پیش‌خور شدن.
- واکنش فوری: [-5m,+5m] و [0m,+15m].
- واکنش کوتاه‌مدت: [0m,+60m] و [0m,+4h].
- ماندگاری: [0m,+24h] و [0m,+72h].
پنجره‌ها باید از timestamp دقیق انتشار و منطقه زمانی استانداردشده ساخته شوند. بیانیه و کنفرانس مطبوعاتی رویدادهای مجزا با شناسه‌های مجزا هستند؛ در صورت هم‌پوشانی، پنجرهٔ ارتباطی مرکب نیز گزارش شود.

### ۴) Placebo و گروه کنترل
رویداد واقعی با همان روز هفته و ساعت در هفته‌های مجاور یا روزهای بدون رویداد مقایسه شود. آزمون placebo باید نشان دهد جهش مشاهده‌شده صرفاً ناشی از الگوی ساعتی/روز هفته نیست. برای هر رویداد کنترل‌های هم‌زمان مانند خبرهای بزرگ دیگر، نقدینگی، funding، تغییرات spread و وضعیت بازار ثبت شوند.

### ۵) شواهد پژوهشی
مقاله Finance Research Letters در ۲۰۲۶ با ۴۱ اعلامیه FOMC (ژانویه ۲۰۲۱ تا ژانویه ۲۰۲۶) گزارش می‌کند قدر مطلق بازده ساعتی BTC در ساعت پس از اعلام از ۰٫۶۶٪ به ۱٫۲۵٪ افزایش یافته و حجم دلاری حدود ۲٫۵۴ برابر شده است. این نتیجه افزایش نوسان/فعالیت را نشان می‌دهد، نه جهت بازده یا سیگنال خرید/فروش. مطالعه از matched-week controls، hour-matched placebos، HAC inference و replication بین صرافی‌ها استفاده می‌کند.
مطالعه New York Fed با عنوان The Bitcoin–Macro Disconnect (2023) نیز هشدار می‌دهد که رابطه BTC با اخبار کلان ممکن است ضعیف یا ناپایدار باشد؛ بنابراین نباید اثر کلان را از پیش مفروض گرفت. پژوهش ۲۰۲۵ درباره نوسان BTC و ETH نیز اهمیت تفکیک دورهٔ پیش از انتشار، حین انتشار و پس از آن را برجسته می‌کند.

### ۶) خروجی Event Study برای Storm
برای هر دارایی/رویداد ذخیره شود: event_id, asset, event_timestamp_utc, estimation_window, event_window, expected_return, actual_return, abnormal_return, cumulative_abnormal_return, absolute_return, realized_volatility, volume_ratio, spread_change, control_group_id, placebo_result, confounder_flags, sample_size, standard_error, p_value, confidence_interval, data_quality, evidence_refs, model_version.

### ۷) محدودیت‌ها و گیت تصمیم
- AR مثبت معادل پیش‌بینی رشد آینده نیست؛ AR منفی نیز به‌تنهایی دستور فروش نیست.
- اگر داده‌های کنترل یا timestamp ناقص باشند، نتیجه باید INSUFFICIENT_DATA/UNKNOWN شود.
- اگر placebo اثر مشابه نشان دهد، attribution به خبر تضعیف می‌شود.
- اگر خبرهای هم‌زمان جدی باشند، رویداد باید confounded علامت‌گذاری شود یا از برآورد علّی کنار گذاشته شود.
- نتیجه آماری باید همراه با اندازه اثر، فاصله اطمینان، تعداد رویداد و تکرار خارج از نمونه گزارش شود.
- این بخش specification آموزشی است؛ هنوز کد، دیتاست event-study یا مدل آموزش‌دیده‌ای ایجاد نشده است.

### منابع
- Yang & Wang (2026), Scheduled FOMC statements and intraday macro event risk in cryptocurrency markets, Finance Research Letters: https://doi.org/10.1016/j.frl.2026.110073
- Benigno & Rosa (2023), The Bitcoin–Macro Disconnect, Federal Reserve Bank of New York Staff Report 1052: https://www.newyorkfed.org/research/staff_reports/sr1052.html
- Ben Omrane et al. (2025), Exploring volatility reactions in cryptocurrency markets using intraday macroeconomic news analysis: https://doi.org/10.1016/j.iref.2025.104509
- Financial event-study abnormal-return methodology, Harvard Business School paper: https://www.hbs.edu/ris/Publication%20Files/16-021_9f43f33c-94bd-4107-b0e0-cf06b5e3c72a.pdf

## درس ۶۴ — بخش چهارم: Cross-Asset Transmission و Lead-Lag

### اصل
Lead-Lag به‌تنهایی علیت نیست. تقدم زمانی ممکن است ناشی از عامل مشترک، تفاوت نقدشوندگی، ساعت معاملات، کیفیت timestamp یا نویز باشد. Storm باید فرضیهٔ پیشرو بودن را با چند روش مستقل و کنترل عوامل مشترک آزمایش کند.

### شواهد پژوهشی
1. Guo, Sang, Tu & Wang (2024), Cross-cryptocurrency return predictability, Journal of Economic Dynamics and Control 163, 104863, DOI: 10.1016/j.jedc.2024.104863. شواهدی از قدرت پیش‌بینی بازده گذشته سایر رمزارزها گزارش می‌کند؛ این نتیجه به‌تنهایی علیت یا ثبات دائمی رابطه را ثابت نمی‌کند.
2. Price discovery in bitcoin spot and futures markets (2025), Journal of International Money and Finance 159, 103415. چارچوب Hayashi-Yoshida را برای داده‌های پرتراکنش و ناهم‌زمان به کار می‌گیرد و بر دشواری اندازه‌گیری رهبری بازار تأکید دارد.
3. Kroner, Mohammed & Vega (draft, 20 March 2026), How Do Cryptocurrencies Price Economic News? گزارش می‌کند واکنش‌های زمانی رمزارزها به اخبار کلان آمریکا از نظر اندازه و جهت بیشتر به سهام آمریکا شباهت دارد تا ارزهای فیات یا کالاها؛ پیش‌نویس پژوهشی است و نباید حکم قطعی تلقی شود.
4. Chernoff (2026), Bitcoin, Ethereum, and the Ambiguity of Price Discovery: A Multi-Measure High-Frequency Analysis. نتایج وابسته به معیارند: Granger و معیارهای spillover الزاماً یک جهت رهبری واحد نشان نمی‌دهند.
5. New York Fed Staff Report 1052 (2023), The Bitcoin–Macro Disconnect، نتیجه‌ای محتاطانه درباره واکنش محدود BTC به خبرهای کلان در نمونه آن مطالعه گزارش کرده است. تفاوت نمونه‌ها و دوره‌ها باید حفظ شود.

### چهار روش اندازه‌گیری
1. Cross-correlation در lagهای از پیش تعریف‌شده: رابطه زمانی را توصیف می‌کند، اما به‌تنهایی پیش‌بینی یا علیت را ثابت نمی‌کند.
2. Granger predictive content: می‌سنجد آیا گذشته A اطلاعات پیش‌بینی افزوده برای B دارد، مشروط به گذشته B؛ علیت ساختاری نیست.
3. Information share / Hasbrouck و Gonzalo-Granger: برای بررسی سهم بازارهای مختلف در کشف قیمت؛ در حضور ناهم‌زمانی و sparsity از روش مناسب مانند Hayashi-Yoshida استفاده شود.
4. Impulse response: مسیر واکنش چنددارایی به شوک‌های شناسایی‌شده را بررسی می‌کند؛ شناسایی شوک و فرض‌های مدل باید آشکار باشند.

### کنترل‌های ضروری
- مدل خام با مدل کنترل‌شده برای broad crypto ex-target مقایسه شود؛ هنگام بررسی ETH، شاخص کریپتو نباید ETH را در خود داشته باشد.
- عوامل مشترک مانند دلار، نرخ‌ها، سهام، طلا، نقدینگی، funding و خبرهای هم‌زمان کنترل یا علامت‌گذاری شوند.
- timestampها UTC، کیفیت و منبع داده مشخص، و قیمت‌ها از venueهای هم‌تراز باشند.
- رژیم‌ها و افق‌ها جدا ارزیابی شوند؛ روابط ۱ ثانیه‌ای، ۱ دقیقه‌ای، ۵ دقیقه‌ای، ۱۵ دقیقه‌ای، ۱ ساعته و ۴ ساعته فقط با داده دارای دقت واقعی آزموده شوند.
- آزمون‌های متعدد، پنجره‌های هم‌پوشان، autocorrelation و ناهمسانی واریانس کنترل شوند؛ از FDR یا روش تصحیح مناسب استفاده شود.
- پایداری در walk-forward و رژیم‌های مختلف، confidence interval و حداقل sample size لازم است.

### خروجی پیشنهادی
source_asset, target_asset, lag_interval, cross_corr, granger_pvalue, information_share, common_factor_adjusted, regime, stability_score, sample_size, confidence, data_quality, evidence_refs, model_version.

### گیت تصمیم
اگر رابطه پس از کنترل عوامل مشترک از بین رفت، آن را common-factor association بدان؛ اگر فقط یک معیار آن را تأیید کرد، confidence پایین/نامطمئن بماند؛ اگر داده ناهم‌زمان یا ناکافی است UNKNOWN/INSUFFICIENT_DATA برگردان. این زیرسیستم فقط evidence جانبی برای ارزیابی Storm است و اجازه تغییر candidate membership، ترتیب یا امتیاز Radar را ندارد.

### منابع
- Guo et al. (2024), Cross-cryptocurrency return predictability: https://doi.org/10.1016/j.jedc.2024.104863
- Price discovery in bitcoin spot and futures markets (2025): https://doi.org/10.1016/j.jimonfin.2025.103415
- Kroner, Mohammed & Vega (2026), How Do Cryptocurrencies Price Economic News?: https://users.nber.org/~confer/conf_papers/2387/f238700/f238700.pdf
- Chernoff (2026), Bitcoin, Ethereum, and the Ambiguity of Price Discovery: https://www.mdpi.com/1911-8074/19/9/678
- New York Fed Staff Report 1052: https://www.newyorkfed.org/research/staff_reports/sr1052.html

## شروع پیاده‌سازی درس ۱ — MARKET_STRUCTURE_AND_EXCHANGE_MICROSTRUCTURE

- آموزش مفهومی متوقف شد؛ مسیر کار از این نقطه تبدیل درس‌ها به کد، تست و گزارش اجرایی است.
- ممیزی بسته کامل V23.0.334 نشان داد اجزای موجود شامل Binance/Bybit order-book streams، spread/depth، trade-flow، cross-venue sequence، freshness checks و evidence coverage هستند؛ این اجزا دوباره‌نویسی نشدند.
- ماژول جدید `backend/learning/storm_genesis_market_structure.py` به‌صورت pure و بدون شبکه اضافه شد.
- قرارداد instrument شامل venue، symbol، instrument_type، base_asset، quote_asset، settlement_asset و contract_id است. Spot، linear perpetual، inverse perpetual و dated future جدا می‌مانند؛ قراردادهای سررسیددار با contract_id متمایز می‌شوند.
- محاسبات: best bid/ask، mid، spread bps، microprice، microprice edge، quote depth، depth imbalance، buy/sell quote notional و taker imbalance.
- timestampهای stale/future، book خالی، locked/crossed book و سطوح نامعتبر صریحاً کنترل می‌شوند؛ داده ناموجود impute نمی‌شود.
- خروجی `score=null`, `score_contribution=0`, `entry_ready=false`, `real_orders_enabled=false` دارد. ماژول به Scout/Radar متصل نیست و روی candidate membership/order/score اثر ندارد.
- مدل پایه ۱۳ ویژگی OHLC تغییر نکرده است؛ این خروجی فقط برای Extended Feature pipeline آینده است.
- ۹ تست جدید؛ ۳۰ تست متمرکز در ۶ فایل مرتبط با نتیجه pass؛ py_compile موفق.
- اجرای کل suite در محیط فعلی کامل نشد: ۱۰ تست قدیمی به علت نبود Flask در collection متوقف شدند و اجرای وسیع با کنارگذاشتن آن‌ها به timeout خورد. full-suite pass ادعا نمی‌شود.
- گزارش: `docs/BUILD_REPORT_STORM_GENESIS_LESSON_01_FA.md`.
- فایل الحاقیه: `StormGenesis_V23.0.334_LESSON_01_MARKET_STRUCTURE_PATCH.zip`، SHA256=`190861f203e5fb72bd1752f869e4414fcc4e07ac8a128f8890b9fd13da1e5343`.
- بسته کامل به‌روزشده: `TradingSignalAIPro_V23.0.334_STORM_GENESIS_LESSON_01.zip`، SHA256=`7e9fee85d12aae80b9c56f68ebb938c9a4691fdb6a970362a1ba6cba8a088c10`.
- این تحویل کد اجرایی و تست‌شدهٔ درس ۱ است؛ اتصال به مدل Genesis و ارزیاب مستقل candidateها هنوز انجام نشده است. Radar و وزن عملیاتی آن دست‌نخورده‌اند؛ هیچ ارتقای نسخه یا معامله واقعی انجام نشده است.

---

# ۱۶) شروع کدنویسی اجرایی از درس ۱ — FOUNDATION IMPLEMENTATION

تاریخ ثبت: ۲۰۲۶-۱۱-۲۸

## واقعیت مخزن و مرز نسخه
ممیزی مستقیم GitHub نشان داد README مخزن می‌گوید سورس کامل برنامه هنوز به مخزن منتقل نشده و نسخه مبنای ثبت‌شده در README، V23.0.152 است. بنابراین کدهای زیر یک foundation مستقل و قابل اجرای در خود مخزن هستند؛ اتصال/اجرای کل برنامه V23.0.334 ادعا نمی‌شود. ZIP الحاقی دریافت‌شده در همین گفتگو هم سورس کامل برنامه نیست و چند ماژول و تست مستقل دارد.

## درس ۱ — MARKET_STRUCTURE_AND_EXCHANGE_MICROSTRUCTURE
ماژول مستقل موجود: backend/learning/storm_genesis_market_structure.py
- instrument identity مستقل برای Spot، Linear Perpetual، Inverse Perpetual و Dated Future.
- best bid/ask، mid price، spread bps، microprice، depth و trade-flow.
- داده نامعتبر، stale، locked/crossed و آینده باید رد شود.
- اصلاح زمانی: هر timestamp بزرگ‌تر از observed_at، حتی با اختلاف کوچک، future data است و نباید معتبر پذیرفته شود.
- تست جدید برای skew کوچک timestamp به tests/test_storm_genesis_market_structure.py افزوده شده است؛ اجرای مجدد این تست جدید در محیط محلی این مرحله انجام نشده است.

## درس ۲ — OHLCV_CANDLE_SEMANTICS_AND_TIMEFRAMES
ماژول: backend/learning/storm_genesis_foundation.py
- اعتبارسنجی open/high/low/close/volume و زمان باز/بسته کندل.
- مرتب‌سازی، تشخیص duplicate دقیق و متعارض، تشخیص gap و حذف کندل باز/آینده.
- محاسبه direction، body، wick، range، body-to-range و close-location.
- resampling فقط روی کندل‌های کامل، هم‌تراز UTC و بدون forward-fill یا ساختن کندل از داده ناقص.

## درس ۳ — RETURNS_DRAWDOWN_AND_RISK_DISTRIBUTIONS
- simple return، cumulative return، mean return، sample volatility، downside deviation.
- maximum drawdown، historical VaR و CVaR.
- حداقل پیش‌فرض ۱۰۰ بازده برای status=available؛ نمونه کمتر وضعیت insufficient_data می‌گیرد. این آستانه برای وضعیت قابل‌استفاده‌بودن خروجی محافظه‌کارانه است، نه گواه کفایت آماری برای تصمیم معاملاتی.

## درس ۴ — VOLUME_LIQUIDITY_AND_MARKET_QUALITY
- relative volume در برابر median پنجره‌های قبلی، بدون استفاده از آینده.
- quote volume فقط در صورت وجود داده واقعی.
- واگرایی قیمت/حجم صرفاً توصیفی است.
- spread و depth فقط از ورودی واقعی پذیرفته می‌شوند؛ از OHLCV به‌تنهایی نقدشوندگی ساختگی تخمین زده نمی‌شود.

## درس ۵ — TREND_MARKET_STRUCTURE_AND_SWING_POINTS
- swing high/low با left/right bars.
- pivot فقط در close کندل تأییدکننده منتشر می‌شود؛ بدون close timestamp خروجی lookahead-safe صادر نمی‌شود.
- ساختار روند تا وقتی دو swing high و دو swing low تأییدشده در دسترس نباشد insufficient_structure می‌ماند.

## اجرا و تست
- CLI: python -m backend.learning.storm_genesis_foundation < request.json > result.json
- تست جدید: python -m pytest -q tests/test_storm_genesis_foundation.py
- نتیجه محلی تست‌های جدید: ۲۲ passed.
- py_compile موفق و ورودی نمونه JSON با status=available اجرا شد.
- این عدد فقط تست‌های foundation جدید را پوشش می‌دهد، نه کل test suite پروژه و نه اجرای برنامه کامل.

## قرارداد ایمنی
- read_only=true و shadow_only=true.
- real_orders_enabled=false.
- candidate membership، order و score رادار تغییر نمی‌کنند.
- score_1_to_10 همچنان null است.
- این بسته مدل ML را آموزش نمی‌دهد و هیچ verdict معاملاتی صادر نمی‌کند.


---

# وضعیت پیاده‌سازی اجرایی درس‌های ۶ تا ۱۰

تاریخ ثبت: ۲۰۲۶-۱۱-۲۹  
وضعیت: کد اولیهٔ مستقل در مخزن ثبت شد؛ اجرای تست‌ها و اعتبارسنجی تاریخی هنوز انجام‌نشده است.

## فایل‌ها
- `backend/learning/storm_genesis_context.py`: قابلیت‌های توصیفی درس‌های ۶ تا ۱۰.
- `tests/test_storm_genesis_context.py`: ۲۲ تست متمرکز نوشته‌شده؛ تعداد تابع‌های تست، به معنی تست موفق نیست.

## پوشش درس‌ها
- درس ۶: ATR، realized volatility و برچسب رژیم low/normal/high؛ بدون استنباط جهت بازار.
- درس ۷: پیوت‌های تأییدشده و خوشه‌بندی zoneهای حمایت/مقاومت؛ محل سفارش‌های stop ادعا نمی‌شود.
- درس ۸: delta فقط از aggressor side صریح؛ order-book imbalance/spread، تازگی داده و sequence gaps.
- درس ۹: funding، open interest و liquidation با حفظ واحد و timestamp؛ جهت از OI به‌تنهایی استنباط نمی‌شود.
- درس ۱۰: breadth مقطعی با universe اعلام‌شده، فیلتر دارایی‌های delisted و هم‌ترازی timestamp؛ dominance فقط وقتی همهٔ market capهای لازم موجود باشند.

## محدودیت‌ها و معیار پذیرش
- این ماژول به دادهٔ ورودی متکی است؛ collector زنده یا اتصال به دیتابیس برنامه را پیاده‌سازی نمی‌کند.
- ویژگی‌ها descriptive/context هستند و هنوز مدل آموزش‌دیده، calibration، verdict یا امتیاز ۱ تا ۱۰ تولید نمی‌کنند.
- نتیجه فقط SHADOW_ONLY و read-only است؛ سفارش واقعی و mutation رادار غیرفعال‌اند.
- اجرای ۲۲ تست، py_compile، تست یکپارچه با سورس کامل V23.0.334، replay تاریخی و بررسی look-ahead هنوز تأیید نشده‌اند.
- پیش از استفاده عملی باید قرارداد timestamp/units هر provider با دادهٔ واقعی تطبیق داده شود؛ خصوصاً sequence، contract unit، universe point-in-time و زمان بسته‌شدن کندل.


اصلاح ایمنی پس از بازبینی کد: ورودی OHLCV در ماژول درس‌های ۶ تا ۱۰ فقط با `close_time_ms` و در صورتی پذیرفته می‌شود که زمان بسته‌شدن کندل از `observed_at_ms` جلوتر نباشد؛ timestamp مبهم/زمان باز به‌عنوان جایگزین زمان بسته‌شدن پذیرفته نمی‌شود.

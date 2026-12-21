# ممیزی ۶۴ درس Genesis 64 (گزارش‌محور — بدون تغییر کد)

تاریخ: 2026-12-21  
دامنه: فقط تحلیل (`GenesisLessonRegistry.kt` و `Genesis64Engine.kt` **بدون هیچ‌گونه ویرایش**).  
مرجع کد:
- رجیستری: `app/src/main/java/com/stormsignal/app/domain/engine/GenesisLessonRegistry.kt` (خطوط ۴۶–۱۲۶)
- موتور: `app/src/main/java/com/stormsignal/app/domain/engine/Genesis64Engine.kt` (خطوط ۲۰۵–۳۷۴)
- تحلیلگر روز قبل: `PreviousDayCandleAnalyzer` در `GenesisLessonRegistry.kt` (خطوط ۱۴۸–۳۰۵)

## خلاصه وضعیت ۶۴ درس

- **کامل (37 درس):** مبتنی بر داده واقعی و گیت معتبر `available`/`NaN` (در صورت کمبود داده به‌درستی از رأی‌گیری حذف می‌شوند).
- **تقریبی (25 درس):** از ثابت‌های اکتشافی/خطی، نگاشت پله‌ای، پروکسی، هم‌راستایی ایندکسی بدون تراز UTC، یا گارد ناقص `NaN` استفاده می‌کنند.
- **خالی / Placeholder (2 درس):** مقدار ثابت صریح یا نمایش ثابت جایگزین داده واقعی شده است (**درس ۵۶** و **درس ۶۳**).

## مهم‌ترین یافته‌های ممیزی (به‌ترتیب اولویت)

1. **درس ۶۳ (`Genesis64Engine.kt:373`):** رشته نمایشی `"EstCost=0.16%"` کاملاً هاردکد است و کارمزد واقعی صرافی، اسپرد سفارش یا لیکوییدیتی دفتر سفارش را اندازه نمی‌گیرد (`خالی`).
2. **درس ۵۶ (`Genesis64Engine.kt:327`):** هرگاه `newsItemsAvailable` برقرار باشد، امتیاز ثابت `7.8` برمی‌گرداند بدون محاسبه تعداد، تنوع یا تازگی منابع خبری (`خالی`). همچنین توضیح رجیستری (خط ۱۱۵) عبارت `else 5.5` را ذکر کرده ولی کد `Double.NaN` برمی‌گرداند.
3. **درس ۵۸ (`Genesis64Engine.kt:332-339`):** تنها `ema200Valid` بررسی شده و برای `ema50.isNaN()` یا `ema20.isNaN()` گاردی وجود ندارد؛ روی تاریخچه کوتاه‌تر از ۵۰ کندل، مقایسه `tech.ema20 > tech.ema50` برابر `false` می‌شود و به‌صورت بی‌صدا `-0.35` تزریق می‌کند.
4. **درس‌های ۴۱، ۴۲، ۴۳، ۴۶ و ۴۷ (`Genesis64Engine.kt:126-135, 289-299`):** داده‌ی مرجع `btcBars` بر اساس اندیس انتهای آرایه (`btcBars[btcBars.size - 6]` و `- 21`) بدون تراز زمانی UTC با `closedBars` مقایسه می‌شود (همسو با ریسک `R-09`). علاوه بر این درس ۴۳ به‌جای همبستگی واقعی پیرسون، از `tanh((ret20 + btcRet20) * 8.0)` استفاده می‌کند.
5. **درس ۴۴ (`Genesis64Engine.kt:292-293`):** اختلاف `bullCount - bearCount` بر کل `tech.engines.size` (۱۶) تقسیم می‌شود، نه بر تعداد موتورهای فعال غیر-`N/A`.
6. **درس ۵۳ (`Genesis64Engine.kt:324`)، ۵۴ (`:325`) و ۵۵ (`:326`):** امتیازهای ثابت پله‌ای/دودویی (`2.5/6.4/8.6`، `8.5/4.0`، `4.2/8.2`) بدون سنجش پیوسته تاخیر، سلامت failover یا شدت رویداد.
7. **درس ۳۷ (`Genesis64Engine.kt:278-280`):** در صورت `supertrendLine <= 0.0` مقدار جایگزین `0.5` استفاده می‌شود و گارد حداقل ۱۱ کندل بسته وجود ندارد.
8. **درس ۴۸ (`Genesis64Engine.kt:300`):** به‌جای داده واقعی اهرم/لیکوییدیشن/funding، فقط قدرمطلق بازدهی یک کندل (`ret1`) را پروکسی می‌کند.
9. **درس‌های ۱۰، ۳۵ و ۴۰ (`Genesis64Engine.kt:221, 275, 284`):** وقتی امتیاز `NaN` است (کمبود داده)، `addL` به‌درستی `available = false` می‌کند اما `metricText` همچنان رشته عددی خام (`ADX=NaN` / `MACD=NaN` / `NaN ATR`) تولید می‌کند.
10. **درس ۵۷ (`Genesis64Engine.kt:144-146`) و ۴ (`:209-212`):** در نبود `rsi14` یا `rvol`، جریمه/پاداش فرعی بی‌صدا برابر `0.0` می‌شود.
11. **موتور امتیازدهی `Genesis64Engine.kt:433-481`:** در `genStructFactor` چند مقایسه مثل `tech.adx14 < 20.0` یا `dirRsi < 54.0` در حالت `NaN` برابر `false` می‌شوند (ایمن در جریمه، اما `genCleanRegime` در `:509-529` نیز به‌صورت امن `NEUTRAL` برمی‌گرداند).

## جدول کامل ۶۴ درس

| # | نام درس | دامنه | نقش | ورودی واقعی | تابع / خط پیاده‌سازی | تست مربوط | وضعیت | یادداشت / مقدار ثابت یا placeholder |
|---:|---|---|---|---|---|---|---|---|
| 1 | میکروساختار فشار خرید/فروش | microstructure | DIRECTIONAL | `last.close`, `last.low`, `last.high` | `Genesis64Engine.kt:206` | تجمعی (`StormSignalEnginesTest`) | کامل | موقعیت بسته شدن کندل در رنج |
| 2 | هندسه بدنه و مومنتوم کندل | microstructure | DIRECTIONAL | `last.open`, `last.close`, `last.range` | `Genesis64Engine.kt:207` | تجمعی (`StormSignalEnginesTest`) | کامل | نسبت بدنه به رنج |
| 3 | فشار شدو و رد قیمت (Wick Rejection) | microstructure | DIRECTIONAL | `last.lowerWick`, `last.upperWick`, `last.range` | `Genesis64Engine.kt:208` | تجمعی (`StormSignalEnginesTest`) | کامل | تفاضل شدو پایین و بالا |
| 4 | تداوم کندل قبلی و الگوی انگلف | microstructure | DIRECTIONAL | `last`, `prev`, `tech.rvol`, `atr` | `Genesis64Engine.kt:209-212` | تجمعی | تقریبی | اگر `rvol` برابر `NaN` باشد `engulfBonus` بی‌صدا `0.0` می‌شود |
| 5 | بازدهی ۵ کندلی کوتاه‌مدت | microstructure | DIRECTIONAL | `closedBars[n-6..n-1]`, `atrPct` | `Genesis64Engine.kt:213` | تجمعی | کامل | گیت `n > 6`، در غیر این صورت `NaN` |
| 6 | بازدهی ۲۰ کندلی میانی | microstructure | DIRECTIONAL | `closedBars[n-21..n-1]`, `atrPct` | `Genesis64Engine.kt:214` | تجمعی | کامل | گیت `n > 21`، در غیر این صورت `NaN` |
| 7 | بازدهی ۶۰ کندلی ساختاری | microstructure | DIRECTIONAL | `closedBars[n-61..n-1]`, `atrPct` | `Genesis64Engine.kt:215` | تجمعی | کامل | گیت `n > 61`، در غیر این صورت `NaN` |
| 8 | فشردگی و انبساط رنج کندل | microstructure | QUALITY | `last.range`, `atr` | `Genesis64Engine.kt:216` | تجمعی | تقریبی | جریمه خطی اکتشافی `7.5 - |range/atr - 1.2| * 1.4` |
| 9 | چیدمان میانگین‌های EMA 20/50/200 | structure | DIRECTIONAL | `Engine[trend_ema_ribbon]` | `Genesis64Engine.kt:220` | تجمعی | کامل | مبتنی بر `StrictIndicatorMath` پس از اصلاح #9 |
| 10 | قدرت جهت‌دار ADX و DMI | structure | DIRECTIONAL | `Engine[adx_dmi_regime]`, `tech.adx14` | `Genesis64Engine.kt:221` | `IndicatorMathAndLookaheadTest` (موتور `<29`) | کامل | `metricText` بدون قالب `N/A` هنگام نامعتبر بودن |
| 11 | ساختار داو و شکست BOS/CHoCH | structure | DIRECTIONAL | `Engine[dow_structure_bos_choch]` | `Genesis64Engine.kt:222` | `IndicatorMathAndLookaheadTest` (لوک‌اهد) | کامل | بدون نشت اطلاعات آینده |
| 12 | نواحی کلیدی حمایت و مقاومت | structure | DIRECTIONAL | `Engine[sr_structural_zones]` | `Genesis64Engine.kt:223` | تجمعی | کامل | واکنش S/R بر پایه پیوت تاییدشده |
| 13 | تایید واقعی چندتایم‌فریمی (MTF) | structure | DIRECTIONAL | `mtfAlignments` | `Genesis64Engine.kt:224` | `Ultra50xIntelligenceTest.kt:872` | کامل | در نبود داده `NaN` و `available=false` |
| 14 | ابر ایچیموکو و چیکو اسپن | structure | DIRECTIONAL | `Engine[ichimoku_kinko_hyo]` | `Genesis64Engine.kt:225` | `Ultra50xIntelligenceTest.kt:333,358`، `IndicatorMathAndLookaheadTest` | کامل | حداقل ۷۸ کندل بسته، بدون لوک‌اهد |
| 15 | حراج نهادی VWAP | structure | DIRECTIONAL | `Engine[vwap_auction_confluence]` | `Genesis64Engine.kt:226` | `IndicatorMathAndLookaheadTest` | کامل | با حجم صفر `NaN` و حذف از رأی‌گیری |
| 16 | فاز وایکوف و چرخه بازار | structure | DIRECTIONAL | `Engine[wyckoff_phase]` | `Genesis64Engine.kt:227` | تجمعی | کامل | متصل به موتور وایکوف |
| 17 | اردربلاک‌های فعال (SMC OB) | liquidity | DIRECTIONAL | `Engine[smc_order_blocks]` | `Genesis64Engine.kt:231` | `IndicatorMathAndLookaheadTest` (لوک‌اهد) | کامل | بدون نشت آینده |
| 18 | عدم تعادل و گپ ارزش (FVG) | liquidity | DIRECTIONAL | `Engine[smc_fvg_imbalance]` | `Genesis64Engine.kt:232` | `IndicatorMathAndLookaheadTest` (لوک‌اهد) | کامل | بدون نشت آینده |
| 19 | جاروی نقدینگی (Liquidity Sweep) | liquidity | DIRECTIONAL | `Engine[smc_liquidity_sweeps]` | `Genesis64Engine.kt:233` | `IndicatorMathAndLookaheadTest` (لوک‌اهد) | کامل | بدون نشت آینده |
| 20 | تعادل روند-محور پریمیوم/دیسکانت | liquidity | DIRECTIONAL | `Engine[smc_premium_discount]` | `Genesis64Engine.kt:234` | تجمعی | کامل | متصل به موتور P/D |
| 21 | پروفیل حجم (POC / VAH / VAL) | liquidity | DIRECTIONAL | `tech.poc`, `Engine[volume_profile_poc_va]` | `Genesis64Engine.kt:235-236` | `Ultra50xIntelligenceTest.kt:999`، `IndicatorMathAndLookaheadTest` | کامل | با حجم نامعتبر/صفر `NaN` |
| 22 | جریان سفارش، دلتا و CMF / MFI | liquidity | DIRECTIONAL | `tech.cmf20`, `tech.mfi14`, `Engine[orderflow_delta_volume]` | `Genesis64Engine.kt:237-238` | `Ultra50xIntelligenceTest.kt:999` | کامل | با حجم نامعتبر/صفر `NaN` |
| 23 | عمق نقدینگی و حجم دلاری | liquidity | RISK | `avgQuoteVol` (۲۰ کندل) | `Genesis64Engine.kt:239-240` | `Ultra50xIntelligenceTest.kt:999` | تقریبی | مخرج ثابت `50_000.0` دلار برای همه کلاس‌های دارایی |
| 24 | نسبت حجم خرید به فروش | liquidity | DIRECTIONAL | `upVol`, `dnVol` (۲۰ کندل) | `Genesis64Engine.kt:241` | `Ultra50xIntelligenceTest.kt:999` | تقریبی | تفکیک بر اساس سبز/قرمز بودن کندل، نه aggressor تیک |
| 25 | رژیم نوسان ATR% | volatility | RISK | `tech.atrPct` | `Genesis64Engine.kt:245` | تجمعی | تقریبی | جریمه خطی اکتشافی `8.4 - ...`؛ بدون گارد صریح `atrPct.isNaN()` |
| 26 | فشردگی و انفجار TTM Squeeze | volatility | DIRECTIONAL | `Engine[volatility_keltner_squeeze]` | `Genesis64Engine.kt:246` | تجمعی | کامل | نیاز به BB20 و MACD معتبر پس از اصلاح #9 |
| 27 | خوشه‌بندی نوسان (Volatility Clustering) | volatility | RISK | `tech.bbWidthPct` | `Genesis64Engine.kt:247` | تجمعی | تقریبی | جریمه خطی اکتشافی `7.8 - ...`؛ بدون گارد صریح `isNaN()` |
| 28 | ریسک سقوط ناگهانی (Downside Tail) | volatility | RISK | `worstBarDropPct` (۶۰ کندل) | `Genesis64Engine.kt:248` | تجمعی | تقریبی | جریمه خطی اکتشافی `8.5 - ...` |
| 29 | نسبت شارپ و سورتینو سالانه‌شده | volatility | DIRECTIONAL | `returns60`, `contract.interval` | `Genesis64Engine.kt:249-262` | `Ultra50xIntelligenceTest.kt:894-901` | کامل | سالانه‌سازی واقعی ۲۴/۷؛ تایم‌فریم نامشخص fail-closed |
| 30 | شوک قیمتی و پرش حداکثری | volatility | RISK | `maxAbsJumpPct` (۶۰ کندل) | `Genesis64Engine.kt:263` | تجمعی | تقریبی | جریمه خطی اکتشافی `8.4 - ...` |
| 31 | عمق افت از سقف (Max Drawdown) | volatility | RISK | `maxDdPct` (۱۲۰ کندل) | `Genesis64Engine.kt:264` | تجمعی | تقریبی | جریمه خطی اکتشافی `8.6 - ...` |
| 32 | تاب‌آوری حجمی (RVOL) | volatility | QUALITY | `tech.rvol` | `Genesis64Engine.kt:265-268` | `Ultra50xIntelligenceTest.kt:999` | کامل | با حجم نامعتبر `NaN` و `available=false` |
| 33 | واگرایی عادی/پنهان و قدرت RSI | momentum | DIRECTIONAL | `tech.rsi14`, `Engine[momentum_rsi_multi_div]` | `Genesis64Engine.kt:272` | تجمعی | کامل | گیت `rsi14.isFinite()` و موتور معتبر |
| 34 | شاخص قدرت واقعی (True TSI) | momentum | DIRECTIONAL | `tech.tsi` | `Genesis64Engine.kt:273-274` | تجمعی | کامل | fail-closed در تاریخچه کوتاه |
| 35 | شتاب هیستوگرام MACD | momentum | DIRECTIONAL | `Engine[macd_impulse_accel]` | `Genesis64Engine.kt:275` | `IndicatorMathAndLookaheadTest` (موتور `<35`) | کامل | `metricText` بدون قالب `N/A` هنگام نامعتبر بودن |
| 36 | اسیلاتور نهایی (Ultimate Osc) | momentum | DIRECTIONAL | `tech.ultimateOsc` | `Genesis64Engine.kt:276-277` | تجمعی | کامل | fail-closed در تاریخچه کوتاه |
| 37 | سوپرترند ATR واقعی | momentum | DIRECTIONAL | `tech.supertrendDir`, `supertrendLine`, `atr` | `Genesis64Engine.kt:278-280` | تجمعی | تقریبی | مقدار جایگزین `0.5` در نبود `supertrendLine` و نبود گارد `<11` کندل |
| 38 | جریان پول MFI(14) | momentum | DIRECTIONAL | `tech.mfi14` | `Genesis64Engine.kt:281-282` | `Ultra50xIntelligenceTest.kt:999` | کامل | با حجم صفر/نامعتبر `NaN` |
| 39 | فشار خرید تجمعی OBV | momentum | DIRECTIONAL | `IndicatorMath.obv`, `EMA20(OBV)` | `Genesis64Engine.kt:116-123,283` | `Ultra50xIntelligenceTest.kt:999` | کامل | انتشار `NaN` از اولین حجم نامعتبر |
| 40 | فاصله متعادل از EMA20 | momentum | DIRECTIONAL | `price`, `tech.ema20`, `atr` | `Genesis64Engine.kt:284` | تجمعی | کامل | در `<20` کندل `NaN` می‌شود (`metricText` خام می‌ماند) |
| 41 | قدرت نسبی در برابر بیت‌کوین (RS) | cross_market | DIRECTIONAL | `ret20`, `btcRet20` | `Genesis64Engine.kt:126-135,289` | `Ultra50xIntelligenceTest.kt:872` | تقریبی | مقایسه با ایندکس انتها بدون تراز زمانی UTC (`R-09`) |
| 42 | تایید روند مرجع بیت‌کوین | cross_market | DIRECTIONAL | `btcRet20` | `Genesis64Engine.kt:127-133,290` | `Ultra50xIntelligenceTest.kt:872` | تقریبی | بدون تراز زمانی UTC با کندل نماد |
| 43 | همبستگی ساختار میان‌مدت | cross_market | DIRECTIONAL | `ret20`, `btcRet20` | `Genesis64Engine.kt:291` | `Ultra50xIntelligenceTest.kt:872` | تقریبی | همبستگی واقعی پیرسون نیست؛ صرفاً جمع بازده‌ها + بدون تراز UTC |
| 44 | توازن رای ۱۶ موتور تکنیکال | cross_market | DIRECTIONAL | `bullCount`, `bearCount`, `engines.size` | `Genesis64Engine.kt:292-293` | `StormSignalEnginesTest.kt:141` | تقریبی | تقسیم بر کل ۱۶ موتور به‌جای تعداد موتورهای فعال غیر-`N/A` |
| 45 | عدم تضاد سیگنال‌های پایه | cross_market | QUALITY | `tech.contradictionPenalty` | `Genesis64Engine.kt:294` | تجمعی | تقریبی | جریمه خطی اکتشافی `8.8 - penalty * 14.0` |
| 46 | قدرت نسبی ۵ کندلی در برابر BTC | cross_market | DIRECTIONAL | `ret5`, `btcRet5` | `Genesis64Engine.kt:126-134,295` | `StormSignalEnginesTest.kt:402`, `Ultra50xIntelligenceTest.kt:872` | تقریبی | بدون تراز زمانی UTC با کندل نماد |
| 47 | تعادل شکست سطوح با BTC | cross_market | DIRECTIONAL | `ret20`, `btcRet20` | `Genesis64Engine.kt:296-299` | `Ultra50xIntelligenceTest.kt:872` | تقریبی | ضریب ثابت `0.35` به‌جای بتای غلتان + بدون تراز UTC |
| 48 | ریسک اهرم و لیکوییدیشن بازار | cross_market | RISK | `ret1` | `Genesis64Engine.kt:300` | تجمعی | تقریبی | پروکسی با بازدهی ۱ کندلی؛ داده واقعی لیکوییدیشن/OI ندارد |
| 49 | شاخص ترس و طمع (Fear & Greed) | sentiment_integrity | CONTEXTUAL | `news.fearGreedIndex` | `Genesis64Engine.kt:308-318` | `Ultra50xIntelligenceTest.kt:872` | تقریبی | مقادیر ثابت آستانه‌ای (`4.4` و `5.8`) در نواحی افراطی |
| 50 | سنتیمنت اخبار زنده | sentiment_integrity | CONTEXTUAL | `news.sentimentScore`, `news.items` | `Genesis64Engine.kt:319-321` | `Ultra50xIntelligenceTest.kt:872` | کامل | در نبود خبر زنده `NaN` |
| 51 | سلامت و یکپارچگی OHLCV | sentiment_integrity | QUALITY | `contract.integrityScore` | `Genesis64Engine.kt:322` | `StormPhase3To9UnitTest.kt:349-350` | کامل | متصل به ممیزی واقعی `DataContract` |
| 52 | گپ‌های زمانی و کندل‌های گمشده | sentiment_integrity | QUALITY | `contract.missingBars` | `Genesis64Engine.kt:323` | تجمعی | کامل | مبتنی بر `missingBars` واقعی |
| 53 | جداسازی کندل بسته (Non-Repaint) | sentiment_integrity | QUALITY | `contract.closedBarsCount`, `insufficientData` | `Genesis64Engine.kt:324` | تجمعی | تقریبی | امتیاز ثابت پله‌ای `2.5 / 6.4 / 8.6` |
| 54 | پایداری منبع صرافی (Failover) | sentiment_integrity | QUALITY | `contract.monotonicOk`, `contract.source` | `Genesis64Engine.kt:325` | تجمعی | تقریبی | امتیاز دودویی ثابت `8.5 / 4.0` (بدون سنجش تاخیر/cooldown) |
| 55 | ریسک رویدادهای ماکرو و خبری | sentiment_integrity | RISK | `news.highImpactEventRisk` | `Genesis64Engine.kt:326` | `Ultra50xIntelligenceTest.kt:872` | تقریبی | امتیاز دودویی ثابت `4.2 / 8.2` |
| 56 | کیفیت پوشش منابع خبری | sentiment_integrity | CONTEXTUAL | `newsItemsAvailable`, `news.source` | `Genesis64Engine.kt:327` | `Ultra50xIntelligenceTest.kt:872` | **خالی** | امتیاز ثابت `7.8` به‌جای سنجش تعداد/تازگی منابع (عدم تطابق با رجیستری `else 5.5`) |
| 57 | فیلتر فرسودگی و کشیدگی (Exhaustion) | governance | RISK | `distEma20Atr`, `tech.rsi14` | `Genesis64Engine.kt:144-146,331` | تجمعی | تقریبی | در نبود `rsi14`، `rsiPenalty` بی‌صدا `0.0` می‌شود |
| 58 | فیلتر هم‌راستایی روند کوتاه و بلند | governance | DIRECTIONAL | `price`, `tech.ema20`, `tech.ema50`, `tech.ema200` | `Genesis64Engine.kt:332-339` | تجمعی | تقریبی | فقط `ema200Valid` چک شده؛ در `<50` کندل `ema50=NaN` بی‌صدا `-0.35` می‌دهد |
| 59 | نسبت ساختار به نوسان (Signal/Noise) | governance | DIRECTIONAL | `price`, `tech.ema50`, `atr` | `Genesis64Engine.kt:340` | تجمعی | کامل | با `ema50=NaN`، `addL` به‌درستی `available=false` می‌کند |
| 60 | یادگیری کندل تکمیل‌شده روز قبل (Prev-Day) | governance | DIRECTIONAL | `PreviousDayCandleAnalyzer(dailyClosedBars)` | `Genesis64Engine.kt:148-152,342-359` | `Ultra50xIntelligenceTest.kt:867,904`، `StormRobolectricSuiteTest.kt:697,727` | کامل | گیت سخت UTC 00:00، رد تکراری، بدون جایگزین درون‌روزی |
| 61 | تایید فشار حجمی در جهت روند | governance | DIRECTIONAL | `last.close`, `last.open`, `tech.rvol` | `Genesis64Engine.kt:360-363` | `Ultra50xIntelligenceTest.kt:999` | کامل | با حجم نامعتبر `NaN` |
| 62 | اجماع واقعی ۶ دامنه تحلیلی | governance | DIRECTIONAL | `preDomainAvgs` (`d1..d6`) | `Genesis64Engine.kt:366-372` | `StormSignalEnginesTest.kt:142` | کامل | میانگین صرفاً دامنه‌های جهت‌دار دارای داده |
| 63 | تخمین هزینه اجرا و اسلیپیج | governance | RISK | `tech.atrPct` | `Genesis64Engine.kt:373` | تجمعی | **خالی** | رشته ثابت `"EstCost=0.16%"`؛ بدون اسپرد یا کارمزد واقعی صرافی |
| 64 | ممیزی نهایی هماهنگی جنسیس | governance | QUALITY | `contract.integrityScore`, `exhaustionQuality` | `Genesis64Engine.kt:374` | تجمعی | تقریبی | ترکیب خطی دوباره از درس ۵۱ و ۵۷ |

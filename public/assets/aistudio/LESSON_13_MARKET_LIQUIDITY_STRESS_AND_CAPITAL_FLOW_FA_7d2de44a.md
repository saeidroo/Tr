# درس ۱۳ — فشار نقدشوندگی و جریان سرمایه (Market Liquidity Stress & Capital Flow)

> وضعیت فعلی: **موتور توصیفی Liquidity Stress و Capital Flow پیاده‌سازی و تست شده است.**
> تابع: `analyze_liquidity_stress_and_capital_flow` در `backend/learning/storm_genesis_advanced.py`.
> اتصال: `run_advanced(payload)` ← `lessons["13"]`.
> امتیاز درس: `None`؛ سفارش‌های دفتر یا turnover به‌تنهایی اثبات‌کنندهٔ ورود/خروج خالص سرمایه نیستند.

## ۱. هدف و مرزبندی

درس ۱۳ باید دو پرسش مستقل را پاسخ دهد:

1. آیا معامله‌گر می‌تواند با هزینه و اثر قیمتی محدود وارد یا خارج شود؟ (Liquidity)
2. آیا دادهٔ قابل اتکا از جابه‌جایی خالص سرمایه بین بازارها، صرافی‌ها یا زنجیره‌ها وجود دارد؟ (Capital Flow)

نقدشوندگی توان معامله با سرعت و بدون اثر قیمتی بزرگ است. جریان سفارش (Order Flow) خرید و فروش تهاجمی ثبت‌شده را نشان می‌دهد. جریان سرمایه خالص (Net Capital Flow) ادعای متفاوت و قوی‌تری است و برای آن دادهٔ جریان ورودی/خروجی با تعریف دقیق لازم است.

حجم بالا مساوی ورود سرمایه نیست؛ هر معامله هم خریدار دارد و هم فروشنده. افزایش turnover فقط گردش معامله را نشان می‌دهد.

## ۲. سنجه‌های اصلی نقدشوندگی

### ۲.۱ Bid–Ask Spread

\[
Spread_{bps}=\frac{Ask_1-Bid_1}{(Ask_1+Bid_1)/2}\times 10,000
\]

اسپرد کمتر معمولاً هزینهٔ فوری عبور از دفتر سفارش را کاهش می‌دهد. اما فقط best bid/ask را می‌سنجد و از عمق سطوح بعدی خبر نمی‌دهد.

### ۲.۲ عمق دفتر سفارش (Displayed Depth)

برای سطوح انتخابی:

\[
D_{bid}=\sum_{j=1}^{L}p^{bid}_j q^{bid}_j,\qquad
D_{ask}=\sum_{j=1}^{L}p^{ask}_j q^{ask}_j
\]

مقادیر quote-notional دو سمت باید در یک واحد پولی مشترک باشند. عمق نمایش‌داده‌شده تضمین اجرای سفارش نیست؛ سفارش‌ها ممکن است قبل از رسیدن معامله لغو یا جابه‌جا شوند.

### ۲.۳ عدم‌تعادل عمق

\[
DepthImbalance=\frac{D_{bid}-D_{ask}}{D_{bid}+D_{ask}}
\]

دامنهٔ نظری در صورت مقادیر نامنفی و مجموع مثبت از -۱ تا +۱ است. این سنجه عدم‌تعادل سفارش‌های نمایش‌داده‌شده را نشان می‌دهد، نه قصد سرمایه‌گذار و نه جهت قطعی قیمت.

### ۲.۴ Price Impact و Slippage

برای اجرای فرضی سفارش خرید با مقدار (Q)، اگر قیمت‌های ask و اندازهٔ قابل اجرا در هر سطح معلوم باشند، میانگین قیمت اجرای فرضی برابر است با:

\[
P_{VWAP}(Q)=\frac{\sum_j p_j x_j}{Q},\qquad \sum_j x_j=Q
\]

و اثر قیمت نسبت به mid:

\[
Impact_{bps}(Q)=\frac{P_{VWAP}(Q)-Mid}{Mid}\times 10,000
\]

برای فروش علامت و سمت دفتر معکوس می‌شود. این محاسبه فقط یک شبیه‌سازی بر اساس snapshot است؛ اجرای واقعی، latency، کارمزد، تغییر دفتر، partial fill و market impact پویا را تضمین نمی‌کند.

**نکتهٔ ممیزی:** کد فعلی درس ۱ در ماژول market_structure، VWAP اجرای فرضی برای اندازهٔ دلخواه سفارش را محاسبه نمی‌کند. این فرمول نیازمندی توسعهٔ آینده است، نه خروجی موجود.

### ۲.۵ حجم و گردش معاملات

کد درس ۴ relative volume و relative quote volume را نسبت به median پنجرهٔ قبلی می‌سنجد. این مقادیر activity را توصیف می‌کنند، اما بدون دادهٔ واحد/بازار یکسان نباید بین ابزارهای مختلف مقایسه شوند.

## ۳. فشار نقدشوندگی چگونه تعریف شود؟

یک snapshot کم‌عمق به‌تنهایی stress نیست. فشار نقدشوندگی باید نسبت به baseline همان instrument، venue و ساعت/شرایط مشابه سنجیده شود.

الگوی تحلیلی پیشنهادی:
- spread نسبت به baseline افزایش معنادار داشته باشد؛
- عمق bid و ask نسبت به baseline کاهش یافته باشد؛
- slippage/price impact برای اندازهٔ سفارش ثابت افزایش یافته باشد؛
- نوسان یا سرعت تغییر قیمت بالا رفته باشد؛
- وضعیت در چند snapshot متوالی تأیید شود، نه یک تصویر منفرد.

نمونهٔ شاخص‌های استانداردشده:

\[
SpreadRatio_t=\frac{Spread_t}{Median(Spread_{t-W:t-1})}
\]

\[
DepthRatio_t=\frac{Depth_t}{Median(Depth_{t-W:t-1})}
\]

این نسبت‌ها فقط وقتی قابل استفاده‌اند که window، venue، instrument، quote currency، عمق سطوح و زمان‌بندی snapshot ثابت و سازگار باشند. اگر baseline صفر، ناکافی یا آلوده به دادهٔ stale باشد، نسبت باید null/unavailable شود.

**هیچ threshold قطعی در این سند تعیین نمی‌شود.** آستانه‌های stress باید با دادهٔ تاریخی، تفکیک دارایی/صرافی و آزمون خارج از نمونه انتخاب شوند.

## ۴. Order Flow با Capital Flow اشتباه نشود

کد market_structure از معاملات عمومی و aggressor side گزارش‌شده توسط صرافی استفاده می‌کند:
- buy quote notional؛
- sell quote notional؛
- total quote notional؛
- taker imbalance؛
- buy share؛
- تعداد معاملات معتبر و timestamp ابتدا/انتها.

\[
TakerImbalance=\frac{BuyNotional-SellNotional}{BuyNotional+SellNotional}
\]

این فقط توازن notional معاملات تهاجمی در پنجرهٔ مشاهده است. هر معامله دو طرف دارد؛ این عدد net inflow سرمایه به کل دارایی یا صرافی نیست و مالک نهایی، قصد معامله‌گر یا منشأ پول را مشخص نمی‌کند.

## ۵. برای ادعای جریان سرمایه چه داده‌ای لازم است؟

قابلیت مستقل آینده باید تعریف روشن و قابل ممیزی داشته باشد:

### الف) Exchange net flows

- ورودی و خروجی دارایی به آدرس‌های صرافی؛
- آدرس‌های برچسب‌گذاری‌شده با منبع و نسخهٔ برچسب؛
- تفکیک انتقال داخلی، wallet reshuffling، bridge و انتقال واقعی؛
- زمان رخداد on-chain و زمان دسترسی/انتشار داده؛
- پوشش شبکه‌ها و صرافی‌ها، خطای انتساب و missing coverage.

\[
NetExchangeFlow=ExchangeInflows-ExchangeOutflows
\]

این مقدار به‌تنهایی خرید یا فروش قطعی را اثبات نمی‌کند؛ انتقال به صرافی می‌تواند برای فروش، وثیقه، custody یا عملیات داخلی باشد.

### ب) Fiat/stablecoin on-off ramps

- ورود و خروج فیات به صرافی‌ها، در صورت وجود منبع معتبر؛
- mint/burn و جابه‌جایی stablecoinها با تفکیک issuer، chain و bridge؛
- تغییر عرضهٔ در گردش از انتقال بین زنجیره‌ای یا جابه‌جایی کیف‌پول جدا شود.

افزایش عرضهٔ stablecoin یا انتقال آن به صرافی مساوی خرید فوری دارایی نیست.

### ج) Cross-venue flow

دادهٔ چند صرافی باید instrument identity، quote currency، زمان، timezone و قرارداد یکسان داشته باشد. انتقال نقدینگی بین venueها نباید به‌اشتباه ورود سرمایه جدید به کل بازار شمرده شود.

## ۶. ریسک‌های داده و تفسیر

- **Spoofing/cancellation:** دفتر سفارش قابل لغو است؛ snapshot نشان‌دهندهٔ سفارش اجراشده نیست.
- **Fragmentation:** نقدینگی بین صرافی‌ها و جفت‌ارزها پراکنده است؛ یک venue نمایندهٔ کل بازار نیست.
- **Venue/instrument mismatch:** spot، linear perpetual، inverse perpetual و futures سررسیددار را ادغام نکن.
- **Staleness/latency:** timestamp رخداد و زمان دریافت باید جدا باشند؛ دادهٔ قدیمی یا آینده حذف شود.
- **Unit mismatch:** base size، quote notional، قرارداد و settlement currency قابل جمع مستقیم نیستند.
- **Wash trading:** OHLCV یا حجم گزارش‌شده به‌تنهایی مالک واقعی و اصالت اقتصادی معامله را اثبات نمی‌کند.
- **Survivorship/coverage:** خروجی provider فقط universe پوشش‌داده‌شده را نشان می‌دهد.
- **Double counting:** معاملهٔ یکسان از trade feed، candle volume و aggregated venue feed نباید سه جریان مستقل شمرده شود.

## ۷. آنچه در سورس V23.0.334 ممیزی‌شده واقعاً وجود دارد

### درس ۴ — `analyze_volume_quality`
فایل: `backend/learning/storm_genesis_foundation.py`

ورودی bars و baseline_window؛ خروجی شامل:
- latest base volume و median prior base volume؛
- relative volume؛
- latest quote volume، median prior quote volume و relative quote volume؛
- volume change و price-volume divergence؛
- spread_bps و bid/ask depth در صورت supplied شدن؛
- depth imbalance در صورت معتبر بودن مقادیر.

محدودیت‌های ثبت‌شده در خود کد: base volume بین instrumentهای مختلف بدون normalization قابل مقایسه نیست؛ displayed depth اجرای تضمینی نیست؛ OHLCV نمی‌تواند wash trading یا beneficial owner را شناسایی کند.

### درس ۱ — `analyze_market_structure`
فایل: `backend/learning/storm_genesis_market_structure.py`

قرارداد ورودی:
- instrument identity شامل venue، symbol، instrument type، base، quote، settlement و contract identity؛
- orderbook با bids/asks و timestamp_ms؛
- trades با price، size، side صریح buy/sell و timestamp_ms؛
- observed_at_ms، max_book_age_ms، max_trade_age_ms و depth_levels.

رفتار واقعی:
- پیش‌فرض book age برابر ۵ ثانیه؛ trade age برابر ۱۸۰ ثانیه؛
- depth_levels پیش‌فرض ۲۰ و دامنهٔ مجاز ۱ تا ۲۰۰؛
- timestamp آینده، stale، book خالی/نامعتبر و crossed/locked book رد می‌شود؛
- spread، mid، microprice، microprice edge، quote depth هر سمت و depth imbalance محاسبه می‌شود؛
- trades نامعتبر، stale و future جداگانه شمرده می‌شوند؛
- buy/sell quote notional، total quote notional، taker imbalance و buy share محاسبه می‌شوند؛
- خروجی read-only، paper-only، بدون real orders، بدون candidate membership/order mutation و با score null است.

محدودیت‌های صریح خروجی: displayed depth تضمین اجرای سفارش نیست؛ حذف سطح دفتر نمی‌گوید سفارش اجرا شده یا لغو؛ aggressor side گزارش‌شدهٔ venue قصد سرمایه‌گذار را اثبات نمی‌کند؛ انواع قرارداد باید جدا بمانند.

### اتصال
در فایل ممیزی‌شده، `run_foundation` می‌تواند درس ۱ را در صورت وجود instrument، orderbook و microstructure_observed_at_ms اجرا کند. `run_context` درس‌های ۶ تا ۱۰ را اجرا می‌کند. موتور یکپارچهٔ درس ۱۳ و اتصال capital flow در این runnerها پیدا نشد.

## ۸. تست‌های موجود و وضعیت اجرای آن‌ها

در `tests/test_storm_genesis_market_structure.py` تست‌های مرتبط شناسایی شدند:
- `test_market_structure_computes_spread_depth_imbalance_and_microprice`
- `test_stale_or_future_orderbook_never_becomes_valid`
- `test_crossed_book_is_rejected_and_trades_remain_separate`
- `test_invalid_stale_and_future_trades_are_counted_not_imputed`
- `test_invalid_numeric_levels_do_not_contaminate_depth`
- `test_spot_and_derivative_identity_are_not_collapsed`
- `test_dated_futures_keep_expiry_contracts_separate`
- `test_dated_future_requires_explicit_contract_identity`
- `test_small_future_skew_is_still_rejected_as_future_data`

در تست‌های context نیز تست‌های درس ۴/۸ دربارهٔ حجم، aggressor side و stale/future orderbook وجود دارند. **در این مرحله تست‌ها فقط شناسایی شده‌اند و اجرا نشده‌اند.**

## ۹. تست‌های الزامی برای تکمیل درس ۱۳

1. spread و depth با baseline معتبر و ثابت؛
2. spread بالا + depth پایین در چند snapshot متوالی؛
3. book stale، future، crossed، ناقص یا دارای duplicate levels؛
4. slippage خرید و فروش برای اندازه‌های ثابت با مصرف چند level؛
5. partial depth: اگر کل سفارش قابل اجرا نیست، باقی‌مانده صریحاً گزارش شود؛
6. تغییر quote currency یا contract identity نباید در baseline مخلوط شود؛
7. trades stale/future و side نامعتبر نباید وارد taker imbalance شوند؛
8. volume بالا بدون net-flow evidence نباید به capital inflow تعبیر شود؛
9. exchange net flow باید با انتقال داخلی، bridge و برچسب نامطمئن مواجه شود و coverage را گزارش کند؛
10. duplicate event و trade در چند feed نباید دوباره شمرده شود؛
11. دادهٔ آینده یا دیررس باید با event time و availability time کنترل شود؛
12. خروجی lesson باید score null بماند و Radar را تغییر ندهد.

## ۱۰. چک‌لیست

- [x] تابع‌های واقعی volume و market structure بررسی شدند.
- [x] فرمول‌ها و محدودیت‌های spread، depth و taker imbalance ثبت شدند.
- [x] مرز order flow و capital flow روشن شد.
- [x] تست‌های موجود شناسایی شدند؛ اجرای تست ادعا نمی‌شود.
- [x] نبود موتور جامع درس ۱۳ و نبود capital-flow connector ثبت شد.
- [ ] طراحی schema برای exchange/on-chain flow و provenance.
- [ ] پیاده‌سازی liquidity baseline و stress persistence.
- [ ] پیاده‌سازی slippage/price impact با اندازهٔ سفارش و partial fill.
- [ ] پیاده‌سازی capital-flow مستقل با پوشش و خطای انتساب.
- [ ] افزودن تست‌ها و اجرای واقعی.
- [ ] اتصال sidecar بدون تغییر Radar و مدل پایهٔ ۱۳ ویژگی.

## ۱۱. منابع

1. Angerer, Gramlich & Hanke (2025), *Order Book Liquidity on Crypto Exchanges*, Journal of Risk and Financial Management. بررسی spread، depth، imbalance و variation در چند صرافی: https://www.mdpi.com/1911-8074/18/3/124
2. S&P Global, *A dive into liquidity demographics for crypto asset trading*. چهار معیار volume، spread، depth و slippage و پراکندگی نقدشوندگی بین venueها: https://www.spglobal.com/en/research-insights/special-reports/liquidity-demographics-for-crypto-asset-trading
3. ESMA (10 April 2024), *Crypto assets: Market structures and EU relevance*. ساختار بازار، تمرکز venueها و سهم fiat-crypto flows: https://www.esma.europa.eu/sites/default/files/2024-04/ESMA50-524821-3153_risk_article_crypto_assets_market_structures_and_eu_relevance.pdf
4. IMF Working Paper 24/133 (June 2024), *Crypto as a Marketplace for Capital Flight*. توضیح می‌دهد که حجم معاملات رمزارز لزوماً با جریان سرمایهٔ برون‌مرزی همبسته نیست: https://www.imf.org/-/media/files/publications/wp/2024/english/wpiea2024133-print-pdf.pdf
5. Brauneis et al. (2022), *Bitcoin unchained: Determinants of cryptocurrency exchange liquidity*, Journal of Empirical Finance. نقش spread، liquidity و price impact در بازار BTC: https://doi.org/10.1016/j.jempfin.2022.08.004




## پیاده‌سازی اجرایی درس ۱۳ — ۲۹ نوامبر ۲۰۲۶

تابع جدید `analyze_liquidity_stress_and_capital_flow` در `backend/learning/storm_genesis_advanced.py` دو مسیر مستقل دارد.

### مسیر نقدشوندگی
- ورودی snapshot باید instrument، quote currency، depth level count، timestamp و available time یکسان/قابل مقایسه داشته باشد.
- spread و مجموع bid/ask quote depth برای هر snapshot باید مثبت و finite باشند.
- برای هر مشاهده، baseline فقط از snapshotهای پیشین همان instrument، quote currency و تعداد level ساخته می‌شود؛ از آینده برای ساخت baseline استفاده نمی‌شود.
- نسبت spread و depth نسبت به median گذشته محاسبه می‌شود. policy thresholdهای `spread_ratio_min` و `depth_ratio_max` و `persistence_count` را caller باید صریحاً بدهد؛ threshold عمومی و از پیش کالیبره‌شده ادعا نمی‌شود.
- یک snapshot منفرد stress پایدار نیست؛ تعداد مشاهدات متوالی مطابق policy بررسی می‌شود.

### مسیر جریان سرمایه
- هر event باید direction از نوع inflow/outflow، amount مثبت، unit، source، instrument و زمان رخداد/دسترسی داشته باشد.
- eventهای تکراری deduplicate و شناسه‌های متعارض حذف می‌شوند.
- مجموع‌ها جداگانه برای هر source و unit گزارش می‌شوند؛ واحدهای متفاوت با هم جمع نمی‌شوند.
- این مسیر جریان انتقال گزارش‌شده را توصیف می‌کند و net exchange/on-chain flow را به خرید بازار تعبیر نمی‌کند.

این دو مسیر از Order Flow و Volume جدا هستند: turnover و aggressive trade به‌تنهایی اثبات‌کنندهٔ ورود خالص سرمایه نیستند. خروجی صریح `capital_flow_is_not_order_flow=True` دارد.

**محدودیت‌ها:** اجرای فرضی VWAP/slippage برای Q، شناسایی مالک نهایی، اثبات برچسب آدرس‌های صرافی و capital-flow cross-venue هنوز پیاده نشده‌اند. تشخیص stress صرفاً طبق policy caller است، نه آستانهٔ universal.



### کنترل تکمیلی پنجرهٔ جریان سرمایه و شناسهٔ رویداد
- جریان سرمایه با `flow_window_ms` محدود می‌شود؛ پیش‌فرض ۲۴ ساعت است و در خروجی نیز `window_start_ms` ثبت می‌شود. رویداد قدیمی، حتی اگر تازه به provider رسیده باشد، وارد مجموع جریان جاری نمی‌شود.
- هر event باید زمان در دسترس‌شدن >= زمان رخداد داشته باشد. زمان‌های غیرممکن invalid می‌شوند.
- event بدون `event_id` می‌تواند صرفاً در آمار توصیفی نمایش داده شود، اما status کل flow برابر partial خواهد بود؛ چون deduplication مطمئن ممکن نیست.
- snapshot دفتر نیز `available_at_ms >= timestamp_ms` را الزام می‌کند.

تست‌های تکمیلی: جریان خارج از پنجره، event فاقد ID، زمان دسترسی پیش از رخداد و timestamp snapshot نامعتبر.

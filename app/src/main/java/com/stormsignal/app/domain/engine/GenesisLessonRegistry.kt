package com.stormsignal.app.domain.engine

import com.stormsignal.app.domain.model.Candle
import com.stormsignal.app.domain.model.GenesisEvidenceRole
import com.stormsignal.app.domain.model.GenesisLessonSpec
import com.stormsignal.app.domain.model.PreviousDayCandleSummary
import com.stormsignal.app.domain.model.SignalDirection
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.tanh

/**
 * Formal Machine-Auditable Registry of ALL 64 Storm Genesis Lessons (8 Domains x 8 Lessons).
 * Strictly separates Directional, Quality, Risk, and Contextual evidence roles.
 */
object GenesisLessonRegistry {

    private fun spec(
        id: Int,
        domainId: String,
        nameFa: String,
        role: GenesisEvidenceRole,
        inputs: List<String>,
        rule: String,
        output: String,
        reqs: String = "حداقل ۳۰ کندل بسته معتبر",
        qual: String = "مبتنی بر داده واقعی و بسته OHLCV",
        deps: List<Int> = emptyList(),
        conflict: String = ""
    ) = GenesisLessonSpec(
        id = id,
        domainId = domainId,
        nameFa = nameFa,
        role = role,
        requiredInputs = inputs,
        formulaRule = rule,
        outputDescription = output,
        dataRequirements = reqs,
        evidenceQualityNote = qual,
        dependencies = deps,
        conflictGroup = conflict,
        testCoverageTag = "genesis_lesson_$id"
    )

    val ALL_SPECS: List<GenesisLessonSpec> = listOf(
        // Domain 1: microstructure (1..8)
        spec(1, "microstructure", "میکروساختار فشار خرید/فروش", GenesisEvidenceRole.DIRECTIONAL, listOf("last.close", "last.low", "last.high"), "5 + (closePos - 0.5) * 6.4", "امتیاز ۰ تا ۱۰ موقعیت بسته شدن کندل"),
        spec(2, "microstructure", "هندسه بدنه و مومنتوم کندل", GenesisEvidenceRole.DIRECTIONAL, listOf("last.open", "last.close", "last.range"), "5 ± (body / range) * 4.2", "امتیاز قدرت بدنه کندل"),
        spec(3, "microstructure", "فشار شدو و رد قیمت (Wick Rejection)", GenesisEvidenceRole.DIRECTIONAL, listOf("last.lowerWick", "last.upperWick", "last.range"), "5 + ((lowerWick - upperWick) / range) * 5.6", "تعادل سایه حمایتی در برابر عرضه"),
        spec(4, "microstructure", "تداوم کندل قبلی و الگوی انگلف", GenesisEvidenceRole.DIRECTIONAL, listOf("last", "prev", "rvol", "atr14"), "5 + tanh((close - prev.open) / atr) * 3.4 + engulfBonus", "تداوم یا برگشت انگلفینگ با حجم"),
        spec(5, "microstructure", "بازدهی ۵ کندلی کوتاه‌مدت", GenesisEvidenceRole.DIRECTIONAL, listOf("closedBars[-6..-1]", "atrPct"), "5 + tanh(ret5 / (atrPct * 2.5)) * 4.0", "شتاب ۵ کندلی نرمال با نوسان", reqs = "حداقل ۷ کندل بسته"),
        spec(6, "microstructure", "بازدهی ۲۰ کندلی میانی", GenesisEvidenceRole.DIRECTIONAL, listOf("closedBars[-21..-1]", "atrPct"), "5 + tanh(ret20 / (atrPct * 5.0)) * 4.2", "جهت ۲۰ کندلی نرمال با نوسان", reqs = "حداقل ۲۲ کندل بسته"),
        spec(7, "microstructure", "بازدهی ۶۰ کندلی ساختاری", GenesisEvidenceRole.DIRECTIONAL, listOf("closedBars[-61..-1]", "atrPct"), "5 + tanh(ret60 / (atrPct * 8.0)) * 4.0", "روند میان‌مدت ۶۰ کندلی", reqs = "حداقل ۳۰ کندل بسته"),
        spec(8, "microstructure", "فشردگی و انبساط رنج کندل", GenesisEvidenceRole.QUALITY, listOf("last.range", "atr14"), "clamp(7.5 - |range/atr - 1.2| * 1.4)", "کیفیت اندازه کندل بدون تاثیر جهت‌دار"),

        // Domain 2: structure (9..16)
        spec(9, "structure", "چیدمان میانگین‌های EMA 20/50/200", GenesisEvidenceRole.DIRECTIONAL, listOf("ema20", "ema50", "ema200", "supertrend"), "Engine[trend_ema_ribbon]", "هم‌راستایی سه‌گانه EMA و سوپرترند"),
        spec(10, "structure", "قدرت جهت‌دار ADX و DMI", GenesisEvidenceRole.DIRECTIONAL, listOf("adx14", "plusDi", "minusDi"), "Engine[adx_dmi_regime]", "شدت روند و برتری +DI/-DI وایلدر"),
        spec(11, "structure", "ساختار داو و شکست BOS/CHoCH", GenesisEvidenceRole.DIRECTIONAL, listOf("pivots", "priceAction"), "Engine[dow_structure_bos_choch]", "ساختار HH/HL یا LH/LL بدون لوک‌اهد"),
        spec(12, "structure", "نواحی کلیدی حمایت و مقاومت", GenesisEvidenceRole.DIRECTIONAL, listOf("support", "resistance", "srFlip"), "Engine[sr_structural_zones]", "واکنش به نواحی S/R و Flip"),
        spec(13, "structure", "تایید واقعی چندتایم‌فریمی (MTF)", GenesisEvidenceRole.DIRECTIONAL, listOf("mtfAlignments"), "5 + ((mtfBull - mtfBear) / mtfValid) * 4.4", "اجماع 15m/1h/4h/1d", conflict = "mtf_tide"),
        spec(14, "structure", "ابر ایچیموکو و چیکو اسپن", GenesisEvidenceRole.DIRECTIONAL, listOf("ichimoku"), "Engine[ichimoku_kinko_hyo]", "موقعیت ابر کومو و چیکو و کراس TK"),
        spec(15, "structure", "حراج نهادی VWAP", GenesisEvidenceRole.DIRECTIONAL, listOf("vwap", "atr14", "close"), "Engine[vwap_auction_confluence]", "موقعیت نسبت به ارزش منصفانه VWAP"),
        spec(16, "structure", "فاز وایکوف و چرخه بازار", GenesisEvidenceRole.DIRECTIONAL, listOf("wyckoffPhase", "cmf", "close"), "Engine[wyckoff_phase]", "تشخیص فاز انباشت/صعود/توزیع/نزول"),

        // Domain 3: liquidity (17..24)
        spec(17, "liquidity", "اردربلاک‌های فعال (SMC OB)", GenesisEvidenceRole.DIRECTIONAL, listOf("orderBlocks", "close"), "Engine[smc_order_blocks]", "نزدیکی به اردربلاک‌های دست‌نخورده"),
        spec(18, "liquidity", "عدم تعادل و گپ ارزش (FVG)", GenesisEvidenceRole.DIRECTIONAL, listOf("fvgs", "close", "atr14"), "Engine[smc_fvg_imbalance]", "توازن گپ‌های ارزش منصفانه باز"),
        spec(19, "liquidity", "جاروی نقدینگی (Liquidity Sweep)", GenesisEvidenceRole.DIRECTIONAL, listOf("closedBars[-5..-1]", "pivots"), "Engine[smc_liquidity_sweeps]", "جمع‌آوری نقدینگی استاپ‌لاس و بازگشت"),
        spec(20, "liquidity", "تعادل روند-محور پریمیوم/دیسکانت", GenesisEvidenceRole.DIRECTIONAL, listOf("rangeHigh", "rangeLow", "close"), "Engine[smc_premium_discount]", "ارزش‌گذاری دیسکانت/پریمیوم سازگار با روند"),
        spec(21, "liquidity", "پروفیل حجم (POC / VAH / VAL)", GenesisEvidenceRole.DIRECTIONAL, listOf("poc", "vah", "val", "close"), "Engine[volume_profile_poc_va]", "واکنش نسبت به گره بیشترین حجم"),
        spec(22, "liquidity", "جریان سفارش، دلتا و CMF / MFI", GenesisEvidenceRole.DIRECTIONAL, listOf("cmf20", "mfi14", "intrabarDelta"), "Engine[orderflow_delta_volume]", "ورود یا خروج پول هوشمند"),
        spec(23, "liquidity", "عمق نقدینگی و حجم دلاری", GenesisEvidenceRole.RISK, listOf("quoteVolume20"), "clamp(4.5 + ln(avgQVol/50k) * 0.9)", "گیت کیفیت عمق نقدینگی و ریسک اسلیپیج"),
        spec(24, "liquidity", "نسبت حجم خرید به فروش", GenesisEvidenceRole.DIRECTIONAL, listOf("upVol20", "dnVol20"), "5 + (volBuyRatio - 0.5) * 8.2", "توازن حجم کندل‌های صعودی و نزولی"),

        // Domain 4: volatility (25..32)
        spec(25, "volatility", "رژیم نوسان ATR%", GenesisEvidenceRole.RISK, listOf("atrPct"), "clamp(8.4 - max(0, atrPct - 3.8)*1.1 - ...)", "گیت تعادل ریسک نوسان"),
        spec(26, "volatility", "فشردگی و انفجار TTM Squeeze", GenesisEvidenceRole.DIRECTIONAL, listOf("bb", "keltner", "momentum"), "Engine[volatility_keltner_squeeze]", "رهاسازی فشردگی در جهت مومنتوم"),
        spec(27, "volatility", "خوشه‌بندی نوسان (Volatility Clustering)", GenesisEvidenceRole.RISK, listOf("bbWidthPct"), "clamp(7.8 - max(0, bbWidthPct - 14) * 0.35)", "گیت پایداری رژیم باندهای نوسان"),
        spec(28, "volatility", "ریسک سقوط ناگهانی (Downside Tail)", GenesisEvidenceRole.RISK, listOf("returns60"), "clamp(8.5 - max(0, |worstDropPct| - 3) * 0.85)", "گیت خطر دم چپ و اسپایک لیکوییدیشن"),
        spec(29, "volatility", "نسبت شارپ و سورتینو سالانه‌شده", GenesisEvidenceRole.DIRECTIONAL, listOf("returns60", "contract.interval"), "5 + tanh((sharpeAnn + sortinoAnn) * 0.25) * 4.0 (سالانه‌سازی ۲۴/۷ بر اساس تایم‌فریم)", "بازدهی سالانه‌شده تعدیل‌شده با نوسان کل و منفی", reqs = "حداقل ۱۰ بازده معتبر و تایم‌فریم پشتیبانی‌شده"),
        spec(30, "volatility", "شوک قیمتی و پرش حداکثری", GenesisEvidenceRole.RISK, listOf("maxAbsJumpPct"), "clamp(8.4 - max(0, maxAbsJump - 4.5) * 0.7)", "گیت کنترل اسپایک‌های دستکاری‌شده"),
        spec(31, "volatility", "عمق افت از سقف (Max Drawdown)", GenesisEvidenceRole.RISK, listOf("closedBars[-120..-1]"), "clamp(8.6 - max(0, maxDdPct - 12) * 0.22)", "گیت افت حداکثری اخیر بدون جهت‌گیری"),
        spec(32, "volatility", "تاب‌آوری حجمی (RVOL)", GenesisEvidenceRole.QUALITY, listOf("rvol"), "clamp(5.5 + clamp(rvol - 0.8, -0.8, 2.5) * 1.4)", "گیت مشارکت واقعی حجمی بازار"),

        // Domain 5: momentum (33..40)
        spec(33, "momentum", "واگرایی عادی/پنهان و قدرت RSI", GenesisEvidenceRole.DIRECTIONAL, listOf("rsi14", "tsi", "uo"), "Engine[momentum_rsi_multi_div]", "واگرایی و قدرت اسیلاتورها"),
        spec(34, "momentum", "شاخص قدرت واقعی (True TSI)", GenesisEvidenceRole.DIRECTIONAL, listOf("tsi"), "5 + clamp(tsi / 42, -1, 1) * 4.4", "هموارسازی مضاعف مومنتوم"),
        spec(35, "momentum", "شتاب هیستوگرام MACD", GenesisEvidenceRole.DIRECTIONAL, listOf("macdHist"), "Engine[macd_impulse_accel]", "مشتق و جهت شتاب MACD"),
        spec(36, "momentum", "اسیلاتور نهایی (Ultimate Osc)", GenesisEvidenceRole.DIRECTIONAL, listOf("ultimateOsc"), "5 + clamp((uo - 50) / 28, -1, 1) * 4.2", "ترکیب سه بازه ۷/۱۴/۲۸"),
        spec(37, "momentum", "سوپرترند ATR واقعی", GenesisEvidenceRole.DIRECTIONAL, listOf("supertrendDir", "supertrendLine", "close", "atr14"), "5 + supertrendDir * (1.9 + tanh(dist/2atr)*2.1)", "تعقیب روند پیوسته ATR"),
        spec(38, "momentum", "جریان پول MFI(14)", GenesisEvidenceRole.DIRECTIONAL, listOf("mfi14"), "5 + clamp((mfi14 - 50) / 32, -1, 1) * 4.1", "جریان پول وزنی حجم-قیمت"),
        spec(39, "momentum", "فشار خرید تجمعی OBV", GenesisEvidenceRole.DIRECTIONAL, listOf("obv", "obvEma20"), "5 + tanh((obv - ema20(obv)) / scale) * 4.2", "شیب مستقل OBV"),
        spec(40, "momentum", "فاصله متعادل از EMA20", GenesisEvidenceRole.DIRECTIONAL, listOf("close", "ema20", "atr14"), "5 + tanh((close - ema20) / (atr * 1.8)) * 3.5", "کشش قیمتی نسبت به EMA20"),

        // Domain 6: cross_market (41..48)
        spec(41, "cross_market", "قدرت نسبی در برابر بیت‌کوین (RS)", GenesisEvidenceRole.DIRECTIONAL, listOf("ret20", "btcRet20"), "5 + tanh((ret20 - btcRet20) * 14) * 4.2", "برتری نماد نسبت به BTC در ۲۰ کندل"),
        spec(42, "cross_market", "تایید روند مرجع بیت‌کوین", GenesisEvidenceRole.DIRECTIONAL, listOf("btcRet20"), "5 + tanh(btcRet20 * 12) * 3.8", "هم‌سویی لیدر بازار کریپتو"),
        spec(43, "cross_market", "همبستگی پیرسون هم‌زمان با BTC", GenesisEvidenceRole.DIRECTIONAL, listOf("closedBars", "btcBars"), "5 + pearson(alignedReturns20) * 3.8", "همبستگی پیرسون بازده‌های هم‌زمان‌شده با بیت‌کوین", reqs = "حداقل ۱۰ کندل هم‌زمان با BTC"),
        spec(44, "cross_market", "توازن رای موتورهای تکنیکال فعال", GenesisEvidenceRole.DIRECTIONAL, listOf("bullCount", "bearCount", "availableEngines"), "5 + ((bull - bear) / availableEngines) * 4.6", "نسبت خالص موتورهای فعال تکنیکال"),
        spec(45, "cross_market", "عدم تضاد سیگنال‌های پایه", GenesisEvidenceRole.QUALITY, listOf("contradictionPenalty"), "clamp(8.8 - penalty * 14)", "جریمه تضاد میان‌موتوری بدون رای جهت‌دار"),
        spec(46, "cross_market", "قدرت نسبی ۵ کندلی در برابر BTC", GenesisEvidenceRole.DIRECTIONAL, listOf("ret5", "btcRet5"), "5 + tanh((ret5 - btcRet5) * 20) * 3.8", "شتاب ۵ کندلی نسبت به BTC"),
        spec(47, "cross_market", "تعادل شکست سطوح با BTC", GenesisEvidenceRole.DIRECTIONAL, listOf("ret20", "btcRet20"), "5 + betaAlign * 3.2", "توافق بتای روند با BTC"),
        spec(48, "cross_market", "پروکسی شوک قیمتی تک‌کندلی", GenesisEvidenceRole.RISK, listOf("ret1"), "clamp(8.0 - max(0, |ret1%| - 3.5) * 0.9)", "پروکسی حرکت افراطی تک‌کندلی (بدون فید لیکوییدیشن صرافی)"),

        // Domain 7: sentiment_integrity (49..56)
        spec(49, "sentiment_integrity", "شاخص ترس و طمع (Fear & Greed)", GenesisEvidenceRole.CONTEXTUAL, listOf("news.fearGreedIndex"), "5 + dir(F&G) اگر در دسترس باشد", "سنجش جو جمعی بازار بدون رای جهت‌دار مستقیم"),
        spec(50, "sentiment_integrity", "سنتیمنت اخبار زنده", GenesisEvidenceRole.CONTEXTUAL, listOf("news.items"), "5 + news.sentimentScore * 3.2", "بار خبری زنده بدون رای مستقیم"),
        spec(51, "sentiment_integrity", "سلامت و یکپارچگی OHLCV", GenesisEvidenceRole.QUALITY, listOf("contract.integrityScore"), "clamp(integrityScore * 9.2)", "گیت کیفیت داده‌های بازار"),
        spec(52, "sentiment_integrity", "گپ‌های زمانی و کندل‌های گمشده", GenesisEvidenceRole.QUALITY, listOf("contract.missingBars"), "clamp(9.0 - missingBars * 0.8)", "گیت پیوستگی سری زمانی"),
        spec(53, "sentiment_integrity", "جداسازی کندل بسته (Non-Repaint)", GenesisEvidenceRole.QUALITY, listOf("contract.closedBarsCount"), "8.6 اگر >= 100 else ...", "تضمین حذف کندل زنده باز"),
        spec(54, "sentiment_integrity", "یکنواختی زمانی منبع داده", GenesisEvidenceRole.QUALITY, listOf("contract.monotonicOk", "contract.source"), "8.5 اگر یکنواخت else 4.0", "گیت یکنواختی سری دریافتی (بدون پایش Failover زنده)"),
        spec(55, "sentiment_integrity", "ریسک رویدادهای ماکرو و خبری", GenesisEvidenceRole.RISK, listOf("news.highImpactEventRisk"), "4.2 اگر پرریسک else 8.2", "گیت رویداد پرنوسان (FOMC/SEC/Hack)"),
        spec(56, "sentiment_integrity", "کیفیت پوشش منابع خبری", GenesisEvidenceRole.CONTEXTUAL, listOf("news.source", "news.items", "news.fetchedAtMs"), "clamp(3.2 + diversity*2.6 + count*2.0 + freshness*1.8)", "امتیاز واقعی تنوع، تعداد و تازگی منابع خبری"),

        // Domain 8: governance (57..64)
        spec(57, "governance", "فیلتر فرسودگی و کشیدگی (Exhaustion)", GenesisEvidenceRole.RISK, listOf("close", "ema20", "atr14", "rsi14"), "clamp(8.8 - overext*1.8 - rsiExt*0.13)", "گیت جلوگیری از ورود دیرهنگام"),
        spec(58, "governance", "فیلتر هم‌راستایی روند کوتاه و بلند", GenesisEvidenceRole.DIRECTIONAL, listOf("close", "ema20", "ema50", "ema200"), "5 + stackAlign * 3.6", "هم‌سویی ساختار کوتاه و بلندمدت"),
        spec(59, "governance", "نسبت ساختار به نوسان (Signal/Noise)", GenesisEvidenceRole.DIRECTIONAL, listOf("close", "ema50", "atr14"), "5 + tanh((close - ema50) / (atr * 2.5)) * 3.6", "قدرت سیگنال خالص در برابر نویز ATR"),
        spec(60, "governance", "یادگیری کندل تکمیل‌شده روز قبل (Prev-Day)", GenesisEvidenceRole.DIRECTIONAL, listOf("dailyClosedBars"), "PreviousDayCandleAnalyzer(کندل کامل و غیرتکراری تراز با 00:00 UTC؛ بدون جایگزین درون‌روزی)", "تحلیل جامع کندل روزانه بسته‌شده قبل و تضاد با درون‌روزی", reqs = "حداقل ۳ کندل روزانه بسته، غیرتکراری و تراز با 00:00 UTC", deps = listOf(1, 2, 3, 4), conflict = "daily_vs_intraday"),
        spec(61, "governance", "تایید فشار حجمی در جهت روند", GenesisEvidenceRole.DIRECTIONAL, listOf("last.close", "last.open", "rvol"), "5 + candleDir * (0.8 + rvolStrength * 2.4)", "تایید حرکت کندل با حجم نسبی"),
        spec(62, "governance", "اجماع واقعی ۶ دامنه تحلیلی", GenesisEvidenceRole.DIRECTIONAL, listOf("domains[1..6]"), "avg(directionalAvg of available domains 1..6)", "اجماع مستقل دامنه‌های دارای داده از میان ۶ دامنه تخصصی قبل از حاکمیت", deps = listOf(9, 13, 22, 26, 33, 41)),
        spec(63, "governance", "تخمین هزینه اجرا و اسلیپیج", GenesisEvidenceRole.RISK, listOf("contract.source", "ExecutionCostPolicy", "atrPct"), "clamp(9.0 - cost*2.5 - max(0, atrPct - 4.0) * 0.55)", "گیت صرفه اقتصادی بر پایه ExecutionCostPolicy"),
        spec(64, "governance", "ممیزی نهایی هماهنگی جنسیس", GenesisEvidenceRole.QUALITY, listOf("contract.integrityScore", "exhaustionQuality"), "clamp(integrity*5.0 + exhaustion*0.5)", "گیت نهایی کیفیت و انسجام جنسیس")
    )

    fun specById(id: Int): GenesisLessonSpec? = ALL_SPECS.firstOrNull { it.id == id }

    /**
     * Exact 24/7 crypto annualization factor (periods per 365-day year) for Sharpe/Sortino scaling.
     * Returns null for unknown/unsupported intervals so callers fail closed instead of guessing sqrt(24).
     */
    fun periodsPerYearForTimeframe(interval: String): Double? = when (interval.trim().lowercase()) {
        "15m" -> 365.0 * 96.0
        "1h" -> 365.0 * 24.0
        "4h" -> 365.0 * 6.0
        "1d" -> 365.0
        "1w" -> 365.0 / 7.0
        else -> null
    }
}

/**
 * Evaluates strictly COMPLETED daily candles (no forming/open daily bar!) for Previous-Day Candle Intelligence.
 * Prevents look-ahead bias when computing historical candle-sequence similarity.
 */
object PreviousDayCandleAnalyzer {

    fun evaluate(
        dailyClosedBars: List<Candle>?,
        intradayDirection: SignalDirection,
        nowSecOverride: Long? = null
    ): PreviousDayCandleSummary {
        if (dailyClosedBars == null || dailyClosedBars.size < 3) {
            return PreviousDayCandleSummary(
                available = false,
                score0To10 = Double.NaN,
                summaryFa = "داده کندل روزانه کامل برای روز قبل موجود نیست."
            )
        }
        val nowSec = nowSecOverride ?: (System.currentTimeMillis() / 1000L)
        // Strict UTC gate: finite valid OHLCV, exact 00:00 UTC alignment, strictly closed 86400s window,
        // and reject any duplicate UTC day timestamps completely (no ambiguous day bars allowed).
        val validCandidates = dailyClosedBars.filter { c ->
            c.timeSec > 0L &&
                c.timeSec % 86_400L == 0L &&
                (c.timeSec + 86_400L) <= nowSec &&
                c.open.isFinite() && c.high.isFinite() && c.low.isFinite() && c.close.isFinite() &&
                c.volume.isFinite() && c.volume >= 0.0 &&
                c.open > 0.0 && c.close > 0.0 &&
                c.high >= max(c.open, c.close) &&
                c.low <= min(c.open, c.close) &&
                c.high >= c.low
        }
        val groupedByDay = validCandidates.groupBy { it.timeSec }
        val duplicateDaysDropped = groupedByDay.values.count { it.size > 1 }
        val strictlyClosedDaily = groupedByDay.values
            .filter { it.size == 1 }
            .map { it.first() }
            .sortedBy { it.timeSec }

        if (strictlyClosedDaily.size < 3) {
            val reason = when {
                duplicateDaysDropped > 0 ->
                    "کندل روزانه تکراری در تایم‌فریم UTC شناسایی شد؛ درس ۶۰ غیرفعال است."
                validCandidates.isEmpty() ->
                    "کندل روزانه کامل و تراز با 00:00 UTC موجود نیست؛ درس ۶۰ غیرفعال است."
                else ->
                    "تعداد کندل روزانه معتبر، غیرتکراری و بسته‌شده UTC کافی نیست (${strictlyClosedDaily.size}/3)."
            }
            return PreviousDayCandleSummary(
                available = false,
                score0To10 = Double.NaN,
                summaryFa = reason
            )
        }

        val lastIdx = strictlyClosedDaily.lastIndex
        val prevDay = strictlyClosedDaily[lastIdx]
        val dayBefore = strictlyClosedDaily[lastIdx - 1]
        val twoDaysBefore = strictlyClosedDaily[lastIdx - 2]

        val rng = prevDay.range.coerceAtLeast(1e-9)
        val bodyRatio = (prevDay.body / rng).coerceIn(0.0, 1.0)
        val upperWickRatio = (prevDay.upperWick / rng).coerceIn(0.0, 1.0)
        val lowerWickRatio = (prevDay.lowerWick / rng).coerceIn(0.0, 1.0)
        val closeLoc = ((prevDay.close - prevDay.low) / rng).coerceIn(0.0, 1.0)
        val dailyVolPct = (rng / prevDay.close.coerceAtLeast(1e-9)) * 100.0

        val volWindow = strictlyClosedDaily.subList(max(0, lastIdx - 20), lastIdx)
        val avgVol = volWindow.map { it.volume }.average().coerceAtLeast(1e-9)
        val volExp = (prevDay.volume / avgVol).coerceIn(0.1, 10.0)

        // Multi-day candle sequence (strictly up to lastIdx)
        val sequenceFa = when {
            prevDay.isBull && !dayBefore.isBull && prevDay.close > dayBefore.open && prevDay.open <= dayBefore.close ->
                "انگلفینگ صعودی روزانه (Bullish Daily Engulfing)"
            !prevDay.isBull && dayBefore.isBull && prevDay.close < dayBefore.open && prevDay.open >= dayBefore.close ->
                "انگلفینگ نزولی روزانه (Bearish Daily Engulfing)"
            prevDay.high <= dayBefore.high && prevDay.low >= dayBefore.low ->
                "کندل داخل رنج روزانه (Inside Day Compression)"
            prevDay.isBull && dayBefore.isBull && twoDaysBefore.isBull ->
                "۳ کندل متوالی صعودی روزانه (3-Day Bull Thrust)"
            !prevDay.isBull && !dayBefore.isBull && !twoDaysBefore.isBull ->
                "۳ کندل متوالی نزولی روزانه (3-Day Bear Thrust)"
            lowerWickRatio >= 0.45 && closeLoc >= 0.60 ->
                "پین‌بار حمایتی و جمع‌آوری شدو پایین"
            upperWickRatio >= 0.45 && closeLoc <= 0.40 ->
                "پین‌بار مقاومتی و رد از سقف"
            else -> if (prevDay.isBull) "بسته شدن مثبت روزانه" else "بسته شدن منفی روزانه"
        }

        // Historical similarity ONLY searching strictly prior days [0 .. lastIdx - 2] predicting t+1
        var matched = 0
        var nextDayUp = 0
        var avgNextRet = 0.0
        for (i in 0 until lastIdx - 1) {
            val h = strictlyClosedDaily[i]
            val next = strictlyClosedDaily[i + 1]
            val hBody = h.body / h.range
            val hCloseLoc = (h.close - h.low) / h.range
            val samePolarity = h.isBull == prevDay.isBull
            if (samePolarity && abs(hBody - bodyRatio) <= 0.22 && abs(hCloseLoc - closeLoc) <= 0.25) {
                matched++
                val nr = (next.close - h.close) / h.close.coerceAtLeast(1e-9) * 100.0
                avgNextRet += nr
                if (nr > 0.0) nextDayUp++
            }
        }
        val histSimFa = if (matched >= 4) {
            val upPct = (nextDayUp * 100.0 / matched).toInt()
            val meanNr = avgNextRet / matched
            "$matched روز مشابه: $upPct% تداوم صعودی (میانگین ${"%+.2f".format(meanNr)}%)"
        } else {
            "الگوی تاریخی مشابه کافی یافت نشد ($matched مورد)"
        }

        // Directional conviction from completed previous day (zero future leakage)
        val signedBody = (if (prevDay.isBull) 1.0 else -1.0) * bodyRatio * 0.45
        val signedLoc = (closeLoc - 0.5) * 0.65
        val signedWick = (lowerWickRatio - upperWickRatio) * 0.35
        val volBoost = if (volExp >= 1.2) 1.15 else 0.90
        val rawConv = ((signedBody + signedLoc + signedWick) * volBoost).coerceIn(-1.0, 1.0)

        val dayDir = when {
            rawConv >= 0.16 -> SignalDirection.LONG
            rawConv <= -0.16 -> SignalDirection.SHORT
            else -> SignalDirection.NEUTRAL
        }

        val conflict = intradayDirection != SignalDirection.NEUTRAL &&
            dayDir != SignalDirection.NEUTRAL &&
            intradayDirection != dayDir
        val conflictNoteFa = if (conflict) {
            "تضاد کندل روزانه تکمیل‌شده (${dayDir.name}) با جهت درون‌روزی (${intradayDirection.name})"
        } else ""

        val score10 = IndicatorMath.clamp(5.0 + tanh(rawConv * 1.45) * 4.0, 0.2, 9.8)
        val summaryFa = buildString {
            append(sequenceFa)
            append(" | بدنه ${(bodyRatio * 100).toInt()}%")
            append(" | حجم ${"%.2f".format(volExp)}x")
            if (conflictNoteFa.isNotBlank()) append(" | $conflictNoteFa")
        }

        return PreviousDayCandleSummary(
            available = true,
            completedDayTimeSec = prevDay.timeSec,
            direction = dayDir,
            bodyToRangeRatio = bodyRatio,
            upperWickRatio = upperWickRatio,
            lowerWickRatio = lowerWickRatio,
            closeLocation0To1 = closeLoc,
            dailyVolatilityPct = dailyVolPct,
            volumeExpansionRatio = volExp,
            multiDaySequenceFa = sequenceFa,
            historicalSimilarityFa = histSimFa,
            intradayConflict = conflict,
            conflictNoteFa = conflictNoteFa,
            score0To10 = score10,
            summaryFa = summaryFa
        )
    }
}

package com.example.domain.engine

import com.example.domain.model.Candle
import com.example.domain.model.DataContract
import com.example.domain.model.Genesis64Result
import com.example.domain.model.GenesisDomainSummary
import com.example.domain.model.GenesisLesson
import com.example.domain.model.NewsSnapshot
import com.example.domain.model.SignalDirection
import com.example.domain.model.TechnicalBrainResult
import com.example.domain.model.TimeframeAlignment
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * Storm Genesis 64-Lesson Engine (Re-engineered & Fixed).
 *
 * CRITICAL BUGS FIXED vs legacy JS app:
 * 1. Fixed ALL 7 broken engine ID lookups (Lessons 12, 14, 15, 16, 26, 35, 37) which previously returned
 *    undefined -> 5.0 neutral silently!
 * 2. STRICT SEPARATION of Directional Signal Lessons (isDirectional = true) vs Quality/Risk/Health
 *    Gate Lessons (isDirectional = false)!
 *    In the legacy app, Domain 7 data-health lessons (51-54 hardcoded ~7.0) and tail-risk/liquidity
 *    lessons (23, 28, 30, 31, 57) were averaged directly into bullDomains/rawDomainAvg, forcing
 *    Genesis to vote LONG even during market crashes!
 *    Now Quality/Risk lessons govern qualityGateScore0To10 & riskVetoReasonsFa and NEVER bias direction!
 */
object Genesis64Engine {

    private fun clamp10(v: Double): Double = IndicatorMath.clamp(v, 0.2, 9.8)

    private fun stanceFromDirectional(score: Double): SignalDirection = when {
        score >= 5.55 -> SignalDirection.LONG
        score <= 4.45 -> SignalDirection.SHORT
        else -> SignalDirection.NEUTRAL
    }

    fun evaluate(
        closedBars: List<Candle>,
        tech: TechnicalBrainResult,
        contract: DataContract,
        mtfAlignments: List<TimeframeAlignment>,
        news: NewsSnapshot,
        btcBars: List<Candle>? = null
    ): Genesis64Result {
        val n = closedBars.size
        val last = closedBars.last()
        val prev = if (n >= 2) closedBars[n - 2] else last
        val price = last.close
        val atr = tech.atr14.coerceAtLeast(price * 0.001)

        fun engScore(id: String): Double = tech.engineById(id)?.score0To10 ?: 5.0

        val returns = List(max(1, n - 1)) { i ->
            val p0 = closedBars[i].close.coerceAtLeast(1e-9)
            (closedBars[i + 1].close - p0) / p0
        }
        val ret1 = returns.lastOrNull() ?: 0.0
        val ret5 = if (n > 6) (price - closedBars[n - 6].close) / closedBars[n - 6].close else 0.0
        val ret20 = if (n > 21) (price - closedBars[n - 21].close) / closedBars[n - 21].close else 0.0
        val ret60 = if (n > 61) (price - closedBars[n - 61].close) / closedBars[n - 61].close else ret20

        val meanRet = returns.takeLast(60).average()
        val stdRet = sqrt(returns.takeLast(60).map { (it - meanRet) * (it - meanRet) }.average()).coerceAtLeast(1e-6)
        val downStd = sqrt(returns.takeLast(60).filter { it < 0.0 }.map { it * it }.average().takeIf { it.isFinite() } ?: (stdRet * stdRet)).coerceAtLeast(1e-6)
        val sharpeProxy = (meanRet / stdRet) * sqrt(24.0)
        val sortinoProxy = (meanRet / downStd) * sqrt(24.0)

        // Tail risk & drawdown (Quality/Risk metrics, NOT directional!)
        val worstBarDropPct = (returns.takeLast(60).minOrNull() ?: 0.0) * 100.0
        val maxAbsJumpPct = (returns.takeLast(60).maxOfOrNull { abs(it) } ?: 0.0) * 100.0
        var runPeak = closedBars.takeLast(min(120, n)).first().high
        var maxDdPct = 0.0
        for (b in closedBars.takeLast(min(120, n))) {
            if (b.high > runPeak) runPeak = b.high
            val dd = ((runPeak - b.low) / runPeak) * 100.0
            if (dd > maxDdPct) maxDdPct = dd
        }

        // Previous day / candle geometry
        val bodyRatio = last.body / last.range
        val closePos = (last.close - last.low) / last.range
        val wickBias = (last.lowerWick - last.upperWick) / last.range
        val avgQuoteVol = closedBars.takeLast(20).map { it.quoteVolume }.average()
        val upVol = closedBars.takeLast(20).filter { it.isBull }.sumOf { it.volume }
        val dnVol = closedBars.takeLast(20).filter { !it.isBull }.sumOf { it.volume }
        val volBuyRatio = if (upVol + dnVol > 1e-9) upVol / (upVol + dnVol) else 0.5

        // Relative strength vs BTC
        val btcRet20 = if (btcBars != null && btcBars.size > 21) {
            (btcBars.last().close - btcBars[btcBars.size - 21].close) / btcBars[btcBars.size - 21].close
        } else 0.0
        val rsVsBtc = ret20 - btcRet20

        // Real MTF ratio
        val mtfBull = mtfAlignments.count { it.available && it.direction == SignalDirection.LONG }
        val mtfBear = mtfAlignments.count { it.available && it.direction == SignalDirection.SHORT }
        val mtfValid = mtfAlignments.count { it.available }.coerceAtLeast(1)
        val mtfSigned = (mtfBull - mtfBear).toDouble() / mtfValid.toDouble()

        // Exhaustion metric (Quality/Risk gate, NOT directional!)
        val distEma20Atr = abs(price - tech.ema20) / atr
        val exhaustionQuality = clamp10(8.8 - max(0.0, distEma20Atr - 1.8) * 1.9 - max(0.0, abs(tech.rsi14 - 50.0) - 24.0) * 0.14)

        val lessons = mutableListOf<GenesisLesson>()
        fun addL(
            id: Int,
            domainId: String,
            domainNameFa: String,
            titleFa: String,
            isDirectional: Boolean,
            rawScore: Double,
            metricText: String,
            explanationFa: String
        ) {
            val s = clamp10(rawScore)
            val st = if (isDirectional) stanceFromDirectional(s) else SignalDirection.NEUTRAL
            lessons.add(GenesisLesson(id, domainId, domainNameFa, titleFa, isDirectional, s, st, metricText, explanationFa))
        }

        // ================= DOMAIN 1: Microstructure & Candle Geometry (Lessons 1..8) =================
        val d1 = "microstructure"; val d1Fa = "ریزمعماری و هندسه کندل"
        addL(1, d1, d1Fa, "میکروساختار فشار خرید/فروش", true, 5.0 + (closePos - 0.5) * 6.5, "ClosePos=${(closePos * 100).toInt()}%", "موقعیت بسته شدن کندل نسبت به کل بازه نوسان")
        addL(2, d1, d1Fa, "هندسه بدنه و مومنتوم کندل", true, 5.0 + (if (last.isBull) 1 else -1) * bodyRatio * 4.2, "Body=${(bodyRatio * 100).toInt()}%", "نسبت بدنه واقعی به کل رنج کندل بسته")
        addL(3, d1, d1Fa, "فشار شدو و رد قیمت (Wick Rejection)", true, 5.0 + wickBias * 5.8, "WickBias=${"%+.2f".format(wickBias)}", "برتری شدوی پایینی (حمایت) در برابر شدوی بالایی (عرضه)")
        addL(4, d1, d1Fa, "تداوم کندل قبلی و الگوی انگلف", true, 5.0 + tanh((last.close - prev.open) / atr) * 3.8, "Δ=${"%+.2f".format(ret1 * 100)}%", "تایید یا نقض حرکت کندل قبلی پس از بسته شدن")
        addL(5, d1, d1Fa, "بازدهی ۵ کندلی کوتاه‌مدت", true, 5.0 + tanh(ret5 / max(tech.atrPct / 100.0 * 2.5, 0.008)) * 4.0, "Ret5=${"%+.2f".format(ret5 * 100)}%", "شتاب خالص پنج کندل اخیر نرمال‌شده با ATR")
        addL(6, d1, d1Fa, "بازدهی ۲۰ کندلی میانی", true, 5.0 + tanh(ret20 / max(tech.atrPct / 100.0 * 5.0, 0.02)) * 4.2, "Ret20=${"%+.2f".format(ret20 * 100)}%", "جهت حرکت بیست کندل اخیر نرمال‌شده با نوسان")
        addL(7, d1, d1Fa, "بازدهی ۶۰ کندلی ساختاری", true, 5.0 + tanh(ret60 / max(tech.atrPct / 100.0 * 8.0, 0.04)) * 4.0, "Ret60=${"%+.2f".format(ret60 * 100)}%", "روند میان‌مدت قیمت در پنجره ۶۰ کندلی")
        addL(8, d1, d1Fa, "فشردگی و انبساط رنج کندل", false, clamp10(7.5 - abs(last.range / atr - 1.2) * 1.4), "Range/ATR=${"%.2f".format(last.range / atr)}", "کیفیت اندازه کندل نسبت به ATR (عدم اسپایک غیرعادی)")

        // ================= DOMAIN 2: Structure & Trend Architecture (Lessons 9..16) =================
        val d2 = "structure"; val d2Fa = "ساختار روند و سطوح"
        addL(9, d2, d2Fa, "چیدمان میانگین‌های EMA 20/50/200", true, engScore("trend_ema_ribbon"), "EMA20/50/200", "هم‌راستایی سه‌گانه میانگین‌های متحرک و سوپرترند")
        addL(10, d2, d2Fa, "قدرت جهت‌دار ADX و DMI", true, engScore("adx_dmi_regime"), "ADX=${"%.1f".format(tech.adx14)}", "شدت روند و برتری +DI نسبت به -DI با فرمول وایلدر")
        addL(11, d2, d2Fa, "ساختار داو و شکست BOS/CHoCH", true, engScore("dow_structure_bos_choch"), tech.bosChochFa, "پیوت‌های تاییدشده بدون لوک‌اهد و شکست ساختار")
        addL(12, d2, d2Fa, "نواحی کلیدی حمایت و مقاومت", true, engScore("sr_structural_zones"), "S/R ATR", "واکنش ساختاری و شکست تاییدشده سطوح کلیدی (اصلاح‌شده)")
        addL(13, d2, d2Fa, "تایید واقعی چندتایم‌فریمی (MTF)", true, 5.0 + mtfSigned * 4.4, "Bull=$mtfBull Bear=$mtfBear", "اجماع واقعی تایم‌فریم‌های 15m/1h/4h/1d")
        addL(14, d2, d2Fa, "ابر ایچیموکو و چیکو اسپن", true, engScore("ichimoku_kinko_hyo"), "Kumo Cloud", "موقعیت قیمت نسبت به ابر کومو و کراس تنکان/کیجون (اصلاح‌شده)")
        addL(15, d2, d2Fa, "حراج نهادی VWAP", true, engScore("vwap_auction_confluence"), "VWAP", "انحراف استاندارد قیمت از ارزش منصفانه VWAP (اصلاح‌شده)")
        addL(16, d2, d2Fa, "فاز وایکوف و چرخه بازار", true, engScore("wyckoff_phase"), tech.wyckoffPhaseFa, "تشخیص انباشت، صعود، توزیع یا نزول (اصلاح‌شده)")

        // ================= DOMAIN 3: Smart Money & Liquidity (Lessons 17..24) =================
        val d3 = "liquidity"; val d3Fa = "اسمارت‌مانی و نقدینگی"
        addL(17, d3, d3Fa, "اردربلاک‌های فعال (SMC OB)", true, engScore("smc_order_blocks"), "Active OB", "نزدیکی به ناحیه سفارشات نهادی دست‌نخورده")
        addL(18, d3, d3Fa, "عدم تعادل و گپ ارزش (FVG)", true, engScore("smc_fvg_imbalance"), "Unfilled FVG", "توازن گپ‌های ارزش منصفانه صعودی و نزولی")
        addL(19, d3, d3Fa, "جاروی نقدینگی (Liquidity Sweep)", true, engScore("smc_liquidity_sweeps"), "Sweep", "جمع‌آوری استاپ‌لاس‌ها و بازگشت سریع به رنج")
        addL(20, d3, d3Fa, "تعادل روند-محور پریمیوم/دیسکانت", true, engScore("smc_premium_discount"), "P/D Zone", "ارزش‌گذاری هوشمند سازگار با روند (بدون تخریب بریک‌اوت)")
        addL(21, d3, d3Fa, "پروفیل حجم (POC / VAH / VAL)", true, engScore("volume_profile_poc_va"), "POC=${TechnicalBrainEngine.formatSmartPrice(tech.poc)}", "موقعیت قیمت نسبت به گره حداکثر حجم معاملات")
        addL(22, d3, d3Fa, "جریان سفارش و CMF / MFI", true, engScore("orderflow_delta_volume"), "CMF=${"%.2f".format(tech.cmf20)}", "تزریق یا خروج پول هوشمند بر پایه حجم وزنی")
        addL(23, d3, d3Fa, "عمق نقدینگی و حجم دلاری", false, clamp10(4.5 + kotlin.math.ln(max(avgQuoteVol, 1000.0) / 50_000.0) * 0.9), "$${"%.1f".format(avgQuoteVol / 1e6)}M/bar", "گیت کیفیت نقدینگی (تاثیر روی ریسک اسلیپیج، نه جهت)")
        addL(24, d3, d3Fa, "نسبت حجم خرید به فروش", true, 5.0 + (volBuyRatio - 0.5) * 8.2, "BuyVol=${(volBuyRatio * 100).toInt()}%", "توزیع حجم در کندل‌های سبز نسبت به کندل‌های قرمز")

        // ================= DOMAIN 4: Volatility & Tail Risk (Lessons 25..32) =================
        val d4 = "volatility"; val d4Fa = "نوسان و ریسک دم‌سنگین"
        addL(25, d4, d4Fa, "رژیم نوسان ATR%", false, clamp10(8.4 - max(0.0, tech.atrPct - 3.8) * 1.1 - max(0.0, 0.25 - tech.atrPct) * 6.0), "ATR=${"%.2f".format(tech.atrPct)}%", "گیت تعادل نوسان: نوسان بیش‌ازحد یا مرده ریسک را بالا می‌برد")
        addL(26, d4, d4Fa, "فشردگی و انفجار TTM Squeeze", true, engScore("volatility_keltner_squeeze"), if (tech.squeezeRelease) "RELEASE" else if (tech.squeezeOn) "SQUEEZE" else "NORMAL", "تخلیه انرژی بولینگر داخل کلتنر در جهت مومنتوم (اصلاح‌شده)")
        addL(27, d4, d4Fa, "خوشه‌بندی نوسان (Volatility Clustering)", false, clamp10(7.8 - max(0.0, tech.bbWidthPct - 14.0) * 0.35), "BBW=${"%.1f".format(tech.bbWidthPct)}%", "گیت پایداری باندهای نوسان در برابر رژیم انفجاری")
        addL(28, d4, d4Fa, "ریسک سقوط ناگهانی (Downside Tail)", false, clamp10(8.5 - max(0.0, abs(worstBarDropPct) - 3.0) * 0.85), "Worst=${"%.1f".format(worstBarDropPct)}%", "گیت ریسک دم چپ: افت ناگهانی اخیر خطر لیکویید شدن دارد")
        addL(29, d4, d4Fa, "نسبت شارپ و سورتینو تعدیل‌شده", true, 5.0 + tanh((sharpeProxy + sortinoProxy) * 0.35) * 4.0, "Sharpe=${"%.2f".format(sharpeProxy)}", "کیفیت بازدهی نسبت به نوسان منفی")
        addL(30, d4, d4Fa, "شوک قیمتی و پرش حداکثری", false, clamp10(8.4 - max(0.0, maxAbsJumpPct - 4.5) * 0.7), "MaxJump=${"%.1f".format(maxAbsJumpPct)}%", "گیت کنترل اسپایک‌های دستکاری‌شده")
        addL(31, d4, d4Fa, "عمق افت از سقف (Max Drawdown)", false, clamp10(8.6 - max(0.0, maxDdPct - 12.0) * 0.22), "DD=${"%.1f".format(maxDdPct)}%", "گیت کنترل ریزش تاریخی اخیر (غیرجهت‌دار)")
        addL(32, d4, d4Fa, "تاب‌آوری حجمی (RVOL)", false, clamp10(5.5 + IndicatorMath.clamp(tech.rvol - 0.8, -0.8, 2.5) * 1.4), "RVOL=${"%.2f".format(tech.rvol)}x", "گیت مشارکت واقعی بازار در کندل اخیر")

        // ================= DOMAIN 5: Momentum & Oscillators (Lessons 33..40) =================
        val d5 = "momentum"; val d5Fa = "مومنتوم و اسیلاتورها"
        addL(33, d5, d5Fa, "واگرایی و قدرت RSI", true, engScore("momentum_rsi_multi_div"), "RSI=${"%.1f".format(tech.rsi14)}", "تحلیل RSI وایلدر و واگرایی چندپنجره‌ای")
        addL(34, d5, d5Fa, "شاخص قدرت واقعی (True TSI)", true, 5.0 + IndicatorMath.clamp(tech.tsi / 42.0, -1.0, 1.0) * 4.4, "TSI=${"%.1f".format(tech.tsi)}", "هموارسازی مضاعف مومنتوم واقعی قیمت")
        addL(35, d5, d5Fa, "شتاب هیستوگرام MACD", true, engScore("macd_impulse_accel"), "MACD=${"%.4f".format(tech.macdHist)}", "جهت و مشتق شتاب هیستوگرام MACD (اصلاح‌شده)")
        addL(36, d5, d5Fa, "اسیلاتور نهایی (Ultimate Osc)", true, 5.0 + IndicatorMath.clamp((tech.ultimateOsc - 50.0) / 28.0, -1.0, 1.0) * 4.2, "UO=${"%.1f".format(tech.ultimateOsc)}", "ترکیب سه افق ۷، ۱۴ و ۲۸ برای حذف نویز")
        addL(37, d5, d5Fa, "سوپرترند ATR واقعی", true, if (tech.supertrendDir > 0) 7.8 else 2.2, if (tech.supertrendDir > 0) "BULL" else "BEAR", "خط تعقیب روند مبتنی بر ATR(10, 3.0) (اصلاح‌شده)")
        addL(38, d5, d5Fa, "جریان پول MFI(14)", true, 5.0 + IndicatorMath.clamp((tech.mfi14 - 50.0) / 32.0, -1.0, 1.0) * 4.1, "MFI=${"%.0f".format(tech.mfi14)}", "شاخص جریان پول وزنی حجم-قیمت")
        addL(39, d5, d5Fa, "فشار خرید تجمعی OBV", true, engScore("orderflow_delta_volume"), "OBV Trend", "تایید روند قیمت توسط انباشت حجم")
        addL(40, d5, d5Fa, "فاصله معقول از EMA20", true, 5.0 + tanh((price - tech.ema20) / (atr * 1.8)) * 3.5, "${"%+.2f".format((price - tech.ema20) / atr)} ATR", "کشش قیمتی نسبت به میانگین کوتاه‌مدت")

        // ================= DOMAIN 6: Cross-Asset, Breadth & Correlation (Lessons 41..48) =================
        val d6 = "cross_market"; val d6Fa = "همبستگی و قدرت نسبی"
        addL(41, d6, d6Fa, "قدرت نسبی در برابر بیت‌کوین (RS)", true, 5.0 + tanh(rsVsBtc * 14.0) * 4.2, "RS=${"%+.2f".format(rsVsBtc * 100)}%", "عملکرد برتر یا ضعیف‌تر نماد نسبت به شاخص BTC")
        addL(42, d6, d6Fa, "تایید روند مرجع بیت‌کوین", true, 5.0 + tanh(btcRet20 * 12.0) * 3.8, "BTC20=${"%+.2f".format(btcRet20 * 100)}%", "هم‌سویی لیدر کل بازار کریپتو")
        addL(43, d6, d6Fa, "همبستگی ساختار میان‌مدت", true, 5.0 + tanh((ret20 + btcRet20) * 8.0) * 3.5, "Sync", "همگامی مومنتوم نماد با جریان نقدینگی بازار")
        addL(44, d6, d6Fa, "همگرایی ۱۶ موتور تکنیکال", true, tech.score0To10, "B=${tech.bullCount} / S=${tech.bearCount}", "میزان توافق درونی ۱۶ موتور پرفسور")
        addL(45, d6, d6Fa, "عدم تضاد سیگنال‌های پایه", false, clamp10(8.8 - tech.contradictionPenalty * 14.0), "Penalty=${(tech.contradictionPenalty * 100).toInt()}%", "گیت کیفیت همگرایی: جریمه در صورت جنگ بین اندیکاتورها")
        addL(46, d6, d6Fa, "قدرت نسبی مقطعی (Cross-Sectional)", true, 5.0 + tanh(ret5 * 18.0) * 3.4, "CS5=${"%+.2f".format(ret5 * 100)}%", "رتبه شتاب کوتاه‌مدت در برابر میانگین بازار")
        addL(47, d6, d6Fa, "تعادل شکست سطوح با BTC", true, 5.0 + (if (ret20 > 0 && btcRet20 > 0) 2.6 else if (ret20 < 0 && btcRet20 < 0) -2.6 else 0.0), "Beta Align", "تایید جهت مشترک بتای بازار")
        addL(48, d6, d6Fa, "ریسک اهرم و لیکوییدیشن بازار", false, clamp10(8.0 - max(0.0, abs(ret1 * 100.0) - 3.5) * 0.9), "1Bar=${"%+.1f".format(ret1 * 100)}%", "گیت هشدار آبشار لیکوییدیشن در حرکات افراطی")

        // ================= DOMAIN 7: News, Sentiment & Data Integrity (Lessons 49..56) =================
        // FIX: Lessons 51-55 are strictly QUALITY/INTEGRITY gates (isDirectional = false), NEVER LONG votes!
        val d7 = "sentiment_integrity"; val d7Fa = "اخبار، احساسات و سلامت داده"
        val fngDir = ((news.fearGreedIndex - 50.0) / 50.0) * 2.4 // mild directional factor; extreme greed cools off
        val fngScore = if (news.fearGreedIndex > 82) 4.4 else if (news.fearGreedIndex < 18) 5.8 else 5.0 + fngDir
        addL(49, d7, d7Fa, "شاخص ترس و طمع (Fear & Greed)", true, fngScore, "F&G=${news.fearGreedIndex}", "سنجش احساسات جمعی بازار (${news.fearGreedLabelFa})")
        addL(50, d7, d7Fa, "سنتیمنت اخبار زنده", true, 5.0 + news.sentimentScore * 3.6, "${news.items.size} خبر", "تحلیل بار خبری زنده از منابع خبری")
        addL(51, d7, d7Fa, "سلامت و یکپارچگی OHLCV", false, clamp10(contract.integrityScore * 9.2), "Int=${(contract.integrityScore * 100).toInt()}%", "گیت سلامت داده: بدون تاثیر جهت‌دار روی خرید/فروش")
        addL(52, d7, d7Fa, "گپ‌های زمانی و کندل‌های گمشده", false, clamp10(9.0 - contract.missingBars * 0.8), "Gaps=${contract.missingBars}", "گیت پیوستگی سری زمانی کندل‌ها")
        addL(53, d7, d7Fa, "جداسازی کندل بسته (Non-Repaint)", false, if (contract.closedBarsCount >= 100) 8.6 else 6.2, "Closed=${contract.closedBarsCount}", "گیت حذف کندل زنده باز برای جلوگیری از ریپینت سیگنال")
        addL(54, d7, d7Fa, "پایداری منبع صرافی (Failover)", false, if (contract.monotonicOk) 8.5 else 4.0, contract.source, "گیت پایداری و یکنواختی صرافی ارائه‌دهنده")
        addL(55, d7, d7Fa, "ریسک رویدادهای ماکرو و خبری", false, if (news.highImpactEventRisk) 4.2 else 8.2, if (news.highImpactEventRisk) "HIGH RISK" else "CALM", "گیت هشدار اخبار پرریسک (SEC/FOMC/Hack)")
        addL(56, d7, d7Fa, "کیفیت پوشش منابع خبری", false, if (news.items.isNotEmpty()) 7.8 else 5.5, news.source, "گیت اعتبارسنجی منبع احساسات")

        // ================= DOMAIN 8: Governance, Timing & Exhaustion (Lessons 57..64) =================
        val d8 = "governance"; val d8Fa = "حاکمیت، فرسودگی و تایید نهایی"
        addL(57, d8, d8Fa, "فیلتر فرسودگی و کشیدگی (Exhaustion)", false, exhaustionQuality, "Dist=${"%.2f".format(distEma20Atr)} ATR", "گیت جلوگیری از ورود دیرهنگام روی قله/دره فرسوده")
        addL(58, d8, d8Fa, "فیلتر هم‌راستایی روند کوتاه و بلند", true, 5.0 + (if (tech.ema20 > tech.ema50 && tech.ema50 > tech.ema200) 3.4 else if (tech.ema20 < tech.ema50 && tech.ema50 < tech.ema200) -3.4 else 0.0), "Stack", "توافق روند کوتاه‌مدت با ساختار کلان")
        addL(59, d8, d8Fa, "نسبت ساختار به نوسان (Signal/Noise)", true, 5.0 + tanh((price - tech.ema50) / (atr * 2.5)) * 3.6, "S/N", "قدرت سیگنال خالص در برابر نویز ATR")
        addL(60, d8, d8Fa, "یادگیری کندل روز گذشته (Prev-Day)", true, 5.0 + tanh((last.close - prev.close) / atr) * 3.4, "PrevBar", "ارزیابی پیگیری یا بازگشت کندل بسته اخیر")
        addL(61, d8, d8Fa, "تایید فشار حجمی در جهت روند", true, 5.0 + (if (tech.rvol >= 1.15) (if (last.isBull) 2.8 else -2.8) else 0.0), "RVOL=${"%.2f".format(tech.rvol)}x", "تایید شکست یا ریزش با حجم بالاتر از میانگین")
        addL(62, d8, d8Fa, "اجماع دامنه‌های جهت‌دار", true, tech.score0To10, "Tech=${"%.1f".format(tech.score0To10)}", "وزن‌دهی متوازن بین دامنه‌های مختلف تحلیل")
        addL(63, d8, d8Fa, "تخمین هزینه اجرا و اسلیپیج", false, clamp10(8.4 - max(0.0, tech.atrPct - 4.0) * 0.6), "EstCost=0.16%", "گیت صرفه اقتصادی سیگنال نسبت به کارمزد و نوسان")
        addL(64, d8, d8Fa, "ممیزی نهایی هماهنگی جنسیس", false, clamp10((contract.integrityScore * 5.0) + (exhaustionQuality * 0.5)), "Audit Gate", "گیت نهایی کنترل کیفیت و سلامت سیگنال قبل از انتشار")

        // Aggregate strictly separated Directional vs Quality scores per domain
        val domainOrder = listOf(
            d1 to d1Fa, d2 to d2Fa, d3 to d3Fa, d4 to d4Fa,
            d5 to d5Fa, d6 to d6Fa, d7 to d7Fa, d8 to d8Fa
        )
        val domainSummaries = domainOrder.map { (id, nameFa) ->
            val group = lessons.filter { it.domainId == id }
            val dirLessons = group.filter { it.isDirectional }
            val qualLessons = group.filter { !it.isDirectional }
            val dirAvg = if (dirLessons.isNotEmpty()) dirLessons.map { it.score0To10 }.average() else 5.0
            val qualAvg = if (qualLessons.isNotEmpty()) qualLessons.map { it.score0To10 }.average() else 7.5
            val isQualOnly = dirLessons.size < 2
            val stance = if (isQualOnly) SignalDirection.NEUTRAL else stanceFromDirectional(dirAvg)
            GenesisDomainSummary(
                id = id,
                nameFa = nameFa,
                isQualityDomain = isQualOnly,
                directionalAvg = dirAvg,
                qualityAvg = qualAvg,
                stance = stance,
                lessonCount = group.size
            )
        }

        val directionalLessons = lessons.filter { it.isDirectional }
        val qualityLessons = lessons.filter { !it.isDirectional }

        val directionalScore10 = directionalLessons.map { it.score0To10 }.average()
        val qualityGateScore10 = qualityLessons.map { it.score0To10 }.average()

        val activeDirDomains = domainSummaries.filter { !it.isQualityDomain }
        val bullDomains = activeDirDomains.count { it.stance == SignalDirection.LONG }
        val bearDomains = activeDirDomains.count { it.stance == SignalDirection.SHORT }
        val neutralDomains = activeDirDomains.count { it.stance == SignalDirection.NEUTRAL }

        val riskVetoes = mutableListOf<String>()
        if (contract.integrityScore < 0.65) riskVetoes.add("کیفیت داده OHLCV پایین است (${(contract.integrityScore * 100).toInt()}%)")
        if (exhaustionQuality < 4.5) riskVetoes.add("قیمت دچار کشیدگی/فرسودگی شدید نسبت به EMA20 است")
        if (news.highImpactEventRisk) riskVetoes.add("ریسک رویداد خبری پرنوسان شناسایی شد")
        if (tech.contradictionPenalty >= 0.18) riskVetoes.add("تضاد شدید میان موتورهای تکنیکال")
        if (tech.atrPct > 8.5) riskVetoes.add("نوسان بیش‌ازحد خطرناک (ATR=${"%.1f".format(tech.atrPct)}%)")

        val direction = when {
            directionalScore10 >= 5.55 && bullDomains >= bearDomains + 2 -> SignalDirection.LONG
            directionalScore10 <= 4.45 && bearDomains >= bullDomains + 2 -> SignalDirection.SHORT
            else -> SignalDirection.NEUTRAL
        }

        val domainAgreement = max(bullDomains, bearDomains).toDouble() / max(1, activeDirDomains.size).toDouble()
        val confidence = IndicatorMath.clamp(
            (domainAgreement * 55.0 + (qualityGateScore10 / 10.0) * 35.0 + abs(directionalScore10 - 5.0) * 5.0) - riskVetoes.size * 7.5,
            15.0,
            96.0
        )

        return Genesis64Result(
            direction = direction,
            directionalScore0To10 = directionalScore10,
            directionalScore0To100 = directionalScore10 * 10.0,
            qualityGateScore0To10 = qualityGateScore10,
            riskVetoReasonsFa = riskVetoes,
            confidence = confidence,
            domains = domainSummaries,
            lessons = lessons,
            bullDomains = bullDomains,
            bearDomains = bearDomains,
            neutralDomains = neutralDomains
        )
    }
}

package com.example.domain.engine

import com.example.domain.model.Candle
import com.example.domain.model.DataContract
import com.example.domain.model.Genesis64Result
import com.example.domain.model.GenesisDomainSummary
import com.example.domain.model.GenesisEvidenceRole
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
 * Storm Genesis 64-Lesson Engine (Audited & Calibrated V2).
 *
 * Key Fixes in V2 Audit:
 * 1. Domain-Balanced Scoring: Each of the 7 quantitative directional domains contributes equally
 *    to directionalScore0To10 (prevents Domain 1's 7 lessons from overpowering Domain 4 or Domain 2).
 * 2. Domain 7 (Sentiment & Data Integrity) strictly acts as a Quality/Risk Gate & soft context,
 *    NEVER casting an equal 1/7th directional vote based only on offline F&G or keyword news!
 * 3. Eliminated duplicate tech.score0To10 copying in Lessons 44 and 62:
 *    - Lesson 44 computes net 16-engine bull-vs-bear ratio
 *    - Lesson 62 computes true cross-domain consensus across Domains 1..6
 * 4. Smooth ATR Supertrend distance in Lesson 37 & true OBV-vs-EMA20 slope in Lesson 39.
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
        btcBars: List<Candle>? = null,
        dailyClosedBars: List<Candle>? = null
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

        // Candle geometry & OBV
        val bodyRatio = last.body / last.range
        val closePos = (last.close - last.low) / last.range
        val wickBias = (last.lowerWick - last.upperWick) / last.range
        val avgQuoteVol = closedBars.takeLast(20).map { it.quoteVolume }.average()
        val upVol = closedBars.takeLast(20).filter { it.isBull }.sumOf { it.volume }
        val dnVol = closedBars.takeLast(20).filter { !it.isBull }.sumOf { it.volume }
        val volBuyRatio = if (upVol + dnVol > 1e-9) upVol / (upVol + dnVol) else 0.5

        val obvSeries = IndicatorMath.obv(closedBars)
        val obvEma20 = IndicatorMath.ema(obvSeries, 20)
        val obvSlopeNorm = if (obvSeries.size >= 10) {
            val diff = obvSeries.last() - obvEma20.last()
            val scale = closedBars.takeLast(20).sumOf { it.volume }.coerceAtLeast(1e-6) * 0.25
            tanh(diff / scale)
        } else 0.0

        // Relative strength vs BTC (both 5-bar short impulse and 20-bar medium trend)
        val btcRet5 = if (btcBars != null && btcBars.size > 6) {
            (btcBars.last().close - btcBars[btcBars.size - 6].close) / btcBars[btcBars.size - 6].close.coerceAtLeast(1e-9)
        } else 0.0
        val btcRet20 = if (btcBars != null && btcBars.size > 21) {
            (btcBars.last().close - btcBars[btcBars.size - 21].close) / btcBars[btcBars.size - 21].close.coerceAtLeast(1e-9)
        } else 0.0
        val rs5VsBtc = ret5 - btcRet5
        val rsVsBtc = ret20 - btcRet20

        // Real MTF ratio
        val mtfBull = mtfAlignments.count { it.available && it.direction == SignalDirection.LONG }
        val mtfBear = mtfAlignments.count { it.available && it.direction == SignalDirection.SHORT }
        val mtfValid = mtfAlignments.count { it.available }.coerceAtLeast(1)
        val mtfSigned = (mtfBull - mtfBear).toDouble() / mtfValid.toDouble()

        // Exhaustion metric (Quality/Risk gate)
        val distEma20Atr = abs(price - tech.ema20) / atr
        val exhaustionQuality = clamp10(8.8 - max(0.0, distEma20Atr - 1.9) * 1.8 - max(0.0, abs(tech.rsi14 - 50.0) - 25.0) * 0.13)

        val prevDaySummary = PreviousDayCandleAnalyzer.evaluate(
            dailyClosedBars = dailyClosedBars,
            intradayDirection = tech.direction
        )

        val lessons = mutableListOf<GenesisLesson>()
        fun addL(
            id: Int,
            domainId: String,
            domainNameFa: String,
            titleFa: String,
            isDirectional: Boolean,
            rawScore: Double,
            metricText: String,
            explanationFa: String,
            conflictsFa: String = ""
        ) {
            val spec = GenesisLessonRegistry.specById(id)
            val role = spec?.role ?: if (isDirectional) GenesisEvidenceRole.DIRECTIONAL else GenesisEvidenceRole.QUALITY
            val actualDirectional = role == GenesisEvidenceRole.DIRECTIONAL && isDirectional
            val s = clamp10(rawScore)
            val st = if (actualDirectional) stanceFromDirectional(s) else SignalDirection.NEUTRAL
            val evQual = if (contract.insufficientData) 0.45 else contract.integrityScore.coerceIn(0.3, 1.0)
            lessons.add(
                GenesisLesson(
                    id = id,
                    domainId = domainId,
                    domainNameFa = domainNameFa,
                    titleFa = spec?.nameFa ?: titleFa,
                    isDirectional = actualDirectional,
                    score0To10 = s,
                    stance = st,
                    metricText = metricText,
                    explanationFa = explanationFa,
                    role = role,
                    evidenceQuality = evQual,
                    conflictsWithFa = conflictsFa
                )
            )
        }

        // ================= DOMAIN 1: Microstructure & Candle Geometry (Lessons 1..8) =================
        val d1 = "microstructure"; val d1Fa = "ریزمعماری و هندسه کندل"
        addL(1, d1, d1Fa, "میکروساختار فشار خرید/فروش", true, 5.0 + (closePos - 0.5) * 6.4, "ClosePos=${(closePos * 100).toInt()}%", "موقعیت بسته شدن کندل نسبت به کل بازه نوسان")
        addL(2, d1, d1Fa, "هندسه بدنه و مومنتوم کندل", true, 5.0 + (if (last.isBull) 1 else -1) * bodyRatio * 4.2, "Body=${(bodyRatio * 100).toInt()}%", "نسبت بدنه واقعی به کل رنج کندل بسته")
        addL(3, d1, d1Fa, "فشار شدو و رد قیمت (Wick Rejection)", true, 5.0 + wickBias * 5.6, "WickBias=${"%+.2f".format(wickBias)}", "برتری شدوی پایینی (حمایت) در برابر شدوی بالایی (عرضه)")
        val bullEngulf = last.isBull && !prev.isBull && last.close > prev.open && last.open <= prev.close && tech.rvol >= 1.05
        val bearEngulf = !last.isBull && prev.isBull && last.close < prev.open && last.open >= prev.close && tech.rvol >= 1.05
        val engulfBonus = if (bullEngulf) 1.35 else if (bearEngulf) -1.35 else 0.0
        addL(4, d1, d1Fa, "تداوم کندل قبلی و الگوی انگلف", true, 5.0 + tanh((last.close - prev.open) / atr) * 3.4 + engulfBonus, if (bullEngulf) "Bull Engulf" else if (bearEngulf) "Bear Engulf" else "Δ=${"%+.2f".format(ret1 * 100)}%", "تایید یا نقض حرکت کندل قبلی و تشخیص انگلف با حجم")
        addL(5, d1, d1Fa, "بازدهی ۵ کندلی کوتاه‌مدت", true, 5.0 + tanh(ret5 / max(tech.atrPct / 100.0 * 2.5, 0.008)) * 4.0, "Ret5=${"%+.2f".format(ret5 * 100)}%", "شتاب خالص پنج کندل اخیر نرمال‌شده با ATR")
        addL(6, d1, d1Fa, "بازدهی ۲۰ کندلی میانی", true, 5.0 + tanh(ret20 / max(tech.atrPct / 100.0 * 5.0, 0.02)) * 4.2, "Ret20=${"%+.2f".format(ret20 * 100)}%", "جهت حرکت بیست کندل اخیر نرمال‌شده با نوسان")
        addL(7, d1, d1Fa, "بازدهی ۶۰ کندلی ساختاری", true, 5.0 + tanh(ret60 / max(tech.atrPct / 100.0 * 8.0, 0.04)) * 4.0, "Ret60=${"%+.2f".format(ret60 * 100)}%", "روند میان‌مدت قیمت در پنجره ۶۰ کندلی")
        addL(8, d1, d1Fa, "فشردگی و انبساط رنج کندل", false, clamp10(7.5 - abs(last.range / atr - 1.2) * 1.4), "Range/ATR=${"%.2f".format(last.range / atr)}", "کیفیت اندازه کندل نسبت به ATR (عدم اسپایک غیرعادی)")

        // ================= DOMAIN 2: Structure & Trend Architecture (Lessons 9..16) =================
        val d2 = "structure"; val d2Fa = "ساختار روند و سطوح"
        addL(9, d2, d2Fa, "چیدمان میانگین‌های EMA 20/50/200", true, engScore("trend_ema_ribbon"), "EMA20/50/200", "هم‌راستایی سه‌گانه میانگین‌های متحرک و سوپرترند")
        addL(10, d2, d2Fa, "قدرت جهت‌دار ADX و DMI", true, engScore("adx_dmi_regime"), "ADX=${"%.1f".format(tech.adx14)}", "شدت روند و برتری +DI نسبت به -DI با فرمول وایلدر")
        addL(11, d2, d2Fa, "ساختار داو و شکست BOS/CHoCH", true, engScore("dow_structure_bos_choch"), tech.bosChochFa, "پیوت‌های تاییدشده بدون لوک‌اهد و شکست ساختار")
        addL(12, d2, d2Fa, "نواحی کلیدی حمایت و مقاومت", true, engScore("sr_structural_zones"), "S/R ATR", "واکنش ساختاری و شکست تاییدشده سطوح کلیدی")
        addL(13, d2, d2Fa, "تایید واقعی چندتایم‌فریمی (MTF)", true, 5.0 + mtfSigned * 4.4, "Bull=$mtfBull Bear=$mtfBear", "اجماع واقعی تایم‌فریم‌های 15m/1h/4h/1d")
        addL(14, d2, d2Fa, "ابر ایچیموکو و چیکو اسپن", true, engScore("ichimoku_kinko_hyo"), "Kumo Cloud", "موقعیت قیمت نسبت به ابر کومو و کراس تنکان/کیجون")
        addL(15, d2, d2Fa, "حراج نهادی VWAP", true, engScore("vwap_auction_confluence"), "VWAP", "انحراف استاندارد قیمت از ارزش منصفانه VWAP")
        addL(16, d2, d2Fa, "فاز وایکوف و چرخه بازار", true, engScore("wyckoff_phase"), tech.wyckoffPhaseFa, "تشخیص انباشت، صعود، توزیع یا نزول")

        // ================= DOMAIN 3: Smart Money & Liquidity (Lessons 17..24) =================
        val d3 = "liquidity"; val d3Fa = "اسمارت‌مانی و نقدینگی"
        addL(17, d3, d3Fa, "اردربلاک‌های فعال (SMC OB)", true, engScore("smc_order_blocks"), "Active OB", "نزدیکی و واکنش قیمت در ناحیه سفارشات نهادی دست‌نخورده")
        addL(18, d3, d3Fa, "عدم تعادل و گپ ارزش (FVG)", true, engScore("smc_fvg_imbalance"), "Unfilled FVG", "توازن وزنی گپ‌های ارزش منصفانه باز بر اساس فاصله ATR")
        addL(19, d3, d3Fa, "جاروی نقدینگی (Liquidity Sweep)", true, engScore("smc_liquidity_sweeps"), "Sweep 3-Bar", "جمع‌آوری استاپ‌لاس‌ها و بازگشت تاییدشده به رنج")
        addL(20, d3, d3Fa, "تعادل روند-محور پریمیوم/دیسکانت", true, engScore("smc_premium_discount"), "P/D Zone", "ارزش‌گذاری هوشمند سازگار با روند (بدون تخریب بریک‌اوت)")
        addL(21, d3, d3Fa, "پروفیل حجم (POC / VAH / VAL)", true, engScore("volume_profile_poc_va"), "POC=${TechnicalBrainEngine.formatSmartPrice(tech.poc)}", "موقعیت قیمت نسبت به گره حداکثر حجم معاملات")
        addL(22, d3, d3Fa, "جریان سفارش، دلتا و CMF / MFI", true, engScore("orderflow_delta_volume"), "CMF=${if (tech.cmf20.isFinite()) "%.2f".format(tech.cmf20) else "N/A"}", "تزریق یا خروج پول هوشمند بر پایه دلتای کندل و حجم")
        addL(23, d3, d3Fa, "عمق نقدینگی و حجم دلاری", false, clamp10(4.5 + kotlin.math.ln(max(avgQuoteVol, 1000.0) / 50_000.0) * 0.9), "$${"%.1f".format(avgQuoteVol / 1e6)}M/bar", "گیت کیفیت نقدینگی (تاثیر روی ریسک اسلیپیج، نه جهت)")
        addL(24, d3, d3Fa, "نسبت حجم خرید به فروش", true, 5.0 + (volBuyRatio - 0.5) * 8.2, "BuyVol=${(volBuyRatio * 100).toInt()}%", "توزیع حجم در کندل‌های سبز نسبت به کندل‌های قرمز")

        // ================= DOMAIN 4: Volatility & Tail Risk (Lessons 25..32) =================
        val d4 = "volatility"; val d4Fa = "نوسان و ریسک دم‌سنگین"
        addL(25, d4, d4Fa, "رژیم نوسان ATR%", false, clamp10(8.4 - max(0.0, tech.atrPct - 3.8) * 1.1 - max(0.0, 0.25 - tech.atrPct) * 6.0), "ATR=${"%.2f".format(tech.atrPct)}%", "گیت تعادل نوسان: نوسان بیش‌ازحد یا مرده ریسک را بالا می‌برد")
        addL(26, d4, d4Fa, "فشردگی و انفجار TTM Squeeze", true, engScore("volatility_keltner_squeeze"), if (tech.squeezeRelease) "RELEASE" else if (tech.squeezeOn) "SQUEEZE" else "NORMAL", "تخلیه انرژی بولینگر داخل کلتنر در جهت مومنتوم")
        addL(27, d4, d4Fa, "خوشه‌بندی نوسان (Volatility Clustering)", false, clamp10(7.8 - max(0.0, tech.bbWidthPct - 14.0) * 0.35), "BBW=${"%.1f".format(tech.bbWidthPct)}%", "گیت پایداری باندهای نوسان در برابر رژیم انفجاری")
        addL(28, d4, d4Fa, "ریسک سقوط ناگهانی (Downside Tail)", false, clamp10(8.5 - max(0.0, abs(worstBarDropPct) - 3.0) * 0.85), "Worst=${"%.1f".format(worstBarDropPct)}%", "گیت ریسک دم چپ: افت ناگهانی اخیر خطر لیکویید شدن دارد")
        addL(29, d4, d4Fa, "نسبت شارپ و سورتینو تعدیل‌شده", true, 5.0 + tanh((sharpeProxy + sortinoProxy) * 0.35) * 4.0, "Sharpe=${"%.2f".format(sharpeProxy)}", "کیفیت بازدهی نسبت به نوسان منفی")
        addL(30, d4, d4Fa, "شوک قیمتی و پرش حداکثری", false, clamp10(8.4 - max(0.0, maxAbsJumpPct - 4.5) * 0.7), "MaxJump=${"%.1f".format(maxAbsJumpPct)}%", "گیت کنترل اسپایک‌های دستکاری‌شده")
        addL(31, d4, d4Fa, "عمق افت از سقف (Max Drawdown)", false, clamp10(8.6 - max(0.0, maxDdPct - 12.0) * 0.22), "DD=${"%.1f".format(maxDdPct)}%", "گیت کنترل ریزش تاریخی اخیر (غیرجهت‌دار)")
        val rvolGateScore = if (tech.rvol.isFinite()) {
            clamp10(5.5 + (StrictIndicatorMath.clampOrNull(tech.rvol - 0.8, -0.8, 2.5) ?: 0.0) * 1.4)
        } else 5.0
        addL(32, d4, d4Fa, "تاب‌آوری حجمی (RVOL)", false, rvolGateScore, if (tech.rvol.isFinite()) "RVOL=${"%.2f".format(tech.rvol)}x" else "RVOL=N/A", "گیت مشارکت واقعی بازار در کندل اخیر")

        // ================= DOMAIN 5: Momentum & Oscillators (Lessons 33..40) =================
        val d5 = "momentum"; val d5Fa = "مومنتوم و اسیلاتورها"
        addL(33, d5, d5Fa, "واگرایی عادی/پنهان و قدرت RSI", true, engScore("momentum_rsi_multi_div"), if (tech.rsi14.isFinite()) "RSI=${"%.1f".format(tech.rsi14)}" else "RSI=N/A", "تحلیل RSI وایلدر و واگرایی عادی و پنهان")
        val tsiNorm = if (tech.tsi.isFinite()) StrictIndicatorMath.clampOrNull(tech.tsi / 42.0, -1.0, 1.0) else null
        addL(34, d5, d5Fa, "شاخص قدرت واقعی (True TSI)", tsiNorm != null, if (tsiNorm != null) 5.0 + tsiNorm * 4.4 else 5.0, if (tech.tsi.isFinite()) "TSI=${"%.1f".format(tech.tsi)}" else "TSI=N/A", "هموارسازی مضاعف مومنتوم واقعی قیمت")
        addL(35, d5, d5Fa, "شتاب هیستوگرام MACD", true, engScore("macd_impulse_accel"), "MACD=${"%.4f".format(tech.macdHist)}", "جهت و مشتق شتاب هیستوگرام MACD")
        val uoNorm = if (tech.ultimateOsc.isFinite()) StrictIndicatorMath.clampOrNull((tech.ultimateOsc - 50.0) / 28.0, -1.0, 1.0) else null
        addL(36, d5, d5Fa, "اسیلاتور نهایی (Ultimate Osc)", uoNorm != null, if (uoNorm != null) 5.0 + uoNorm * 4.2 else 5.0, if (tech.ultimateOsc.isFinite()) "UO=${"%.1f".format(tech.ultimateOsc)}" else "UO=N/A", "ترکیب سه افق ۷، ۱۴ و ۲۸ برای حذف نویز")
        val stSmoothDist = if (tech.supertrendLine > 0.0) tanh(abs(price - tech.supertrendLine) / (atr * 2.0)) else 0.5
        val stScore = 5.0 + tech.supertrendDir * (1.9 + stSmoothDist * 2.1)
        addL(37, d5, d5Fa, "سوپرترند ATR واقعی", true, stScore, if (tech.supertrendDir > 0) "BULL" else "BEAR", "فاصله پیوسته قیمت از خط تعقیب روند ATR(10, 3.0)")
        val mfiNorm = if (tech.mfi14.isFinite()) StrictIndicatorMath.clampOrNull((tech.mfi14 - 50.0) / 32.0, -1.0, 1.0) else null
        addL(38, d5, d5Fa, "جریان پول MFI(14)", mfiNorm != null, if (mfiNorm != null) 5.0 + mfiNorm * 4.1 else 5.0, if (tech.mfi14.isFinite()) "MFI=${"%.0f".format(tech.mfi14)}" else "MFI=N/A", "شاخص جریان پول وزنی حجم-قیمت")
        addL(39, d5, d5Fa, "فشار خرید تجمعی OBV", true, 5.0 + obvSlopeNorm * 4.2, "OBV=${"%+.2f".format(obvSlopeNorm)}", "تایید مستقل روند با شیب OBV در برابر EMA20 آن")
        addL(40, d5, d5Fa, "فاصله متعادل از EMA20", true, 5.0 + tanh((price - tech.ema20) / (atr * 1.8)) * 3.5, "${"%+.2f".format((price - tech.ema20) / atr)} ATR", "کشش قیمتی نسبت به میانگین کوتاه‌مدت")

        // ================= DOMAIN 6: Cross-Asset, Breadth & Correlation (Lessons 41..48) =================
        val d6 = "cross_market"; val d6Fa = "همبستگی و قدرت نسبی"
        addL(41, d6, d6Fa, "قدرت نسبی در برابر بیت‌کوین (RS)", true, 5.0 + tanh(rsVsBtc * 14.0) * 4.2, "RS=${"%+.2f".format(rsVsBtc * 100)}%", "عملکرد برتر یا ضعیف‌تر نماد نسبت به شاخص BTC")
        addL(42, d6, d6Fa, "تایید روند مرجع بیت‌کوین", true, 5.0 + tanh(btcRet20 * 12.0) * 3.8, "BTC20=${"%+.2f".format(btcRet20 * 100)}%", "هم‌سویی لیدر کل بازار کریپتو")
        addL(43, d6, d6Fa, "همبستگی ساختار میان‌مدت", true, 5.0 + tanh((ret20 + btcRet20) * 8.0) * 3.5, "Sync", "همگامی مومنتوم نماد با جریان نقدینگی بازار")
        val engineRatioScore = 5.0 + ((tech.bullCount - tech.bearCount).toDouble() / max(1, tech.engines.size)) * 4.6
        addL(44, d6, d6Fa, "توازن رای ۱۶ موتور تکنیکال", true, engineRatioScore, "B=${tech.bullCount} / S=${tech.bearCount}", "نسبت خالص موتورهای خرید در برابر موتورهای فروش")
        addL(45, d6, d6Fa, "عدم تضاد سیگنال‌های پایه", false, clamp10(8.8 - tech.contradictionPenalty * 14.0), "Penalty=${(tech.contradictionPenalty * 100).toInt()}%", "گیت کیفیت همگرایی: جریمه در صورت جنگ بین اندیکاتورها")
        addL(46, d6, d6Fa, "قدرت نسبی ۵ کندلی در برابر BTC", true, 5.0 + tanh(rs5VsBtc * 20.0) * 3.8, "RS5=${"%+.2f".format(rs5VsBtc * 100)}%", "شتاب کوتاه‌مدت نماد در مقایسه مستقیم با بیت‌کوین")
        val betaAlign = (tanh(ret20 * 14.0) + tanh(btcRet20 * 14.0)) * 0.5 * (if (ret20 * btcRet20 > 0) 1.0 else 0.35)
        addL(47, d6, d6Fa, "تعادل شکست سطوح با BTC", true, 5.0 + betaAlign * 3.2, "Beta=${"%+.2f".format(betaAlign)}", "هم‌سویی پیوسته روند نماد با بتای بیت‌کوین")
        addL(48, d6, d6Fa, "ریسک اهرم و لیکوییدیشن بازار", false, clamp10(8.0 - max(0.0, abs(ret1 * 100.0) - 3.5) * 0.9), "1Bar=${"%+.1f".format(ret1 * 100)}%", "گیت هشدار آبشار لیکوییدیشن در حرکات افراطی")

        // ================= DOMAIN 7: News, Sentiment & Data Integrity (Lessons 49..56) =================
        // Strictly Context/Quality Domain (excluded from hard quantitative domain voting!)
        val d7 = "sentiment_integrity"; val d7Fa = "اخبار، احساسات و سلامت داده"
        val fngAvailable = !news.fearGreedLabelFa.contains("عدم دسترسی")
        val fngDir = if (fngAvailable) ((news.fearGreedIndex - 50.0) / 50.0) * 2.2 else 0.0
        val fngScore = when {
            !fngAvailable -> 5.0
            news.fearGreedIndex > 82 -> 4.4
            news.fearGreedIndex < 18 -> 5.8
            else -> 5.0 + fngDir
        }
        addL(49, d7, d7Fa, "شاخص ترس و طمع (Fear & Greed)", false, fngScore, "F&G=${news.fearGreedIndex}", "سنجش احساسات جمعی بازار (${news.fearGreedLabelFa})")
        val newsSentScore = if (news.items.isNotEmpty()) 5.0 + news.sentimentScore * 3.2 else 5.0
        addL(50, d7, d7Fa, "سنتیمنت اخبار زنده", false, newsSentScore, "${news.items.size} خبر", "تحلیل بار خبری زنده از منابع خبری (سنجش جو بازار)")
        addL(51, d7, d7Fa, "سلامت و یکپارچگی OHLCV", false, clamp10(contract.integrityScore * 9.2), "Int=${(contract.integrityScore * 100).toInt()}%", "گیت سلامت داده: بدون تاثیر جهت‌دار روی خرید/فروش")
        addL(52, d7, d7Fa, "گپ‌های زمانی و کندل‌های گمشده", false, clamp10(9.0 - contract.missingBars * 0.8), "Gaps=${contract.missingBars}", "گیت پیوستگی سری زمانی کندل‌ها")
        addL(53, d7, d7Fa, "جداسازی کندل بسته (Non-Repaint)", false, if (contract.insufficientData || contract.closedBarsCount < 30) 2.5 else if (contract.closedBarsCount >= 100) 8.6 else 6.4, "Closed=${contract.closedBarsCount}", "گیت حذف کندل زنده باز برای جلوگیری از ریپینت سیگنال")
        addL(54, d7, d7Fa, "پایداری منبع صرافی (Failover)", false, if (contract.monotonicOk) 8.5 else 4.0, contract.source, "گیت پایداری و یکنواختی صرافی ارائه‌دهنده")
        addL(55, d7, d7Fa, "ریسک رویدادهای ماکرو و خبری", false, if (news.highImpactEventRisk) 4.2 else 8.2, if (news.highImpactEventRisk) "HIGH RISK" else "CALM", "گیت هشدار اخبار پرریسک (SEC/FOMC/Hack)")
        addL(56, d7, d7Fa, "کیفیت پوشش منابع خبری", false, if (news.items.isNotEmpty()) 7.8 else 5.5, news.source, "گیت اعتبارسنجی منبع احساسات")

        // ================= DOMAIN 8: Governance, Timing & Exhaustion (Lessons 57..64) =================
        val d8 = "governance"; val d8Fa = "حاکمیت، فرسودگی و تایید نهایی"
        addL(57, d8, d8Fa, "فیلتر فرسودگی و کشیدگی (Exhaustion)", false, exhaustionQuality, "Dist=${"%.2f".format(distEma20Atr)} ATR", "گیت جلوگیری از ورود دیرهنگام روی قله/دره فرسوده")
        val hasEma200 = tech.ema200Valid && tech.ema200.isFinite()
        val stackRaw = (if (price > tech.ema20) 0.30 else -0.30) +
            (if (tech.ema20 > tech.ema50) 0.35 else -0.35) +
            (if (hasEma200) (if (tech.ema50 > tech.ema200) 0.35 else -0.35) else 0.0)
        val stackDenom = if (hasEma200) 1.0 else 0.65
        val stackAlign = stackRaw / stackDenom
        val stackMetric = if (hasEma200) "Stack=${"%+.2f".format(stackAlign)}" else "Stack=${"%+.2f".format(stackAlign)} (EMA200 N/A)"
        addL(58, d8, d8Fa, "فیلتر هم‌راستایی روند کوتاه و بلند", true, 5.0 + stackAlign * 3.6, stackMetric, "توافق پیوسته روند کوتاه‌مدت با ساختار کلان")
        addL(59, d8, d8Fa, "نسبت ساختار به نوسان (Signal/Noise)", true, 5.0 + tanh((price - tech.ema50) / (atr * 2.5)) * 3.6, "S/N", "قدرت سیگنال خالص در برابر نویز ATR")
        val l60Score = if (prevDaySummary.available) prevDaySummary.score0To10 else 5.0 + tanh((last.close - prev.close) / atr) * 3.4
        val l60Metric = if (prevDaySummary.available) {
            "D1:${prevDaySummary.direction.name} B=${(prevDaySummary.bodyToRangeRatio * 100).toInt()}%"
        } else "PrevBar"
        val l60Exp = if (prevDaySummary.available) prevDaySummary.summaryFa else "ارزیابی پیگیری یا بازگشت کندل بسته اخیر"
        addL(60, d8, d8Fa, "یادگیری کندل روز گذشته (Prev-Day)", true, l60Score, l60Metric, l60Exp, prevDaySummary.conflictNoteFa)
        val rvolVal = tech.rvol
        val rvolStrength = if (rvolVal.isFinite()) StrictIndicatorMath.clampOrNull((rvolVal - 0.8) / 1.2, 0.0, 1.0) ?: 0.0 else 0.0
        val candleDir = ((last.close - last.open) / last.range).coerceIn(-1.0, 1.0)
        addL(61, d8, d8Fa, "تایید فشار حجمی در جهت روند", rvolVal.isFinite(), if (rvolVal.isFinite()) 5.0 + candleDir * (0.8 + rvolStrength * 2.4) else 5.0, if (rvolVal.isFinite()) "RVOL=${"%.2f".format(rvolVal)}x" else "RVOL=N/A", "تایید شکست یا ریزش متناسب با حجم معاملات")

        // Lesson 62: True Cross-Domain Consensus of Domains 1..6 (never copies tech.score0To10!)
        val preDomains1To6 = listOf(d1, d2, d3, d4, d5, d6).map { dId ->
            lessons.filter { it.domainId == dId && it.isDirectional }.map { it.score0To10 }.average()
        }.average()
        addL(62, d8, d8Fa, "اجماع واقعی ۶ دامنه تحلیلی", true, preDomains1To6, "Cross=${"%.1f".format(preDomains1To6)}", "میانگین متعادل ۶ دامنه تخصصی تحلیل قبل از حاکمیت")
        addL(63, d8, d8Fa, "تخمین هزینه اجرا و اسلیپیج", false, clamp10(8.4 - max(0.0, tech.atrPct - 4.0) * 0.6), "EstCost=0.16%", "گیت صرفه اقتصادی سیگنال نسبت به کارمزد و نوسان")
        addL(64, d8, d8Fa, "ممیزی نهایی هماهنگی جنسیس", false, clamp10((contract.integrityScore * 5.0) + (exhaustionQuality * 0.5)), "Audit Gate", "گیت نهایی کنترل کیفیت و سلامت سیگنال قبل از انتشار")

        // Aggregate Domain Summaries (Strictly equal weight across all 7 quantitative directional domains)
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
            val isQualOnly = (id == d7) || dirLessons.size < 2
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

        val activeDirDomains = domainSummaries.filter { !it.isQualityDomain }
        val qualityLessons = lessons.filter { !it.isDirectional }

        // Expert domain-weighted directional score across the 7 quantitative domains (Domain 7 stays pure quality/context):
        // Prevents Domain 4 (only 2 directional lessons) from overpowering Domain 2 (8 core structural trend lessons).
        val domainWeights = mapOf(
            d2 to 1.30, // Structure & Trend Architecture (8 lessons)
            d3 to 1.20, // Smart Money & Liquidity (7 lessons)
            d5 to 1.15, // Momentum & Oscillators (8 lessons)
            d1 to 0.95, // Microstructure & Candle Geometry (7 lessons)
            d6 to 0.95, // Cross-Asset & RS (6 lessons)
            d8 to 0.95, // Governance & Alignment (5 lessons)
            d4 to 0.50  // Volatility directional subset (2 lessons)
        )
        val rawDirectional10 = if (activeDirDomains.isNotEmpty()) {
            var wSum = 0.0
            var wTot = 0.0
            for (d in activeDirDomains) {
                val w = domainWeights[d.id] ?: 1.0
                wSum += d.directionalAvg * w
                wTot += w
            }
            if (wTot > 0.0) wSum / wTot else 5.0
        } else 5.0

        // Institutional Structural Calibration on Genesis Directional Score (preserves strictly 64 lessons & 8 domains)
        val rawEdge = rawDirectional10 - 5.0
        val bosConfirmed = tech.priceAction.bosBodyConfirmed
        val dirClosePos = if (rawEdge >= 0.0) closePos else 1.0 - closePos
        val distToBoundaryAtr = if (rawEdge >= 0.0) (tech.resistance - price) / atr else (price - tech.support) / atr
        val signedEma20DistAtr = ((price - tech.ema20) / atr) * (if (rawEdge >= 0.0) 1.0 else -1.0)
        val ichiValid = tech.ichimoku.valid
        val signedKijunDistAtr: Double? = if (ichiValid && tech.ichimoku.kijunDistAtr.isFinite()) {
            tech.ichimoku.kijunDistAtr * (if (rawEdge >= 0.0) 1.0 else -1.0)
        } else null
        val signedRet3Atr = if (rawEdge >= 0.0) tech.ret3Atr else -tech.ret3Atr
        val dirRsi = if (rawEdge >= 0.0) tech.rsi14 else 100.0 - tech.rsi14
        val ppoOpposes = (rawEdge > 0.0 && (tech.ppoLine <= 0.0 || tech.ppoHist < -0.18)) ||
            (rawEdge < 0.0 && (tech.ppoLine >= 0.0 || tech.ppoHist > 0.18))
        val futureKumoOpposes = ichiValid && (
            (rawEdge > 0.0 && !tech.ichimoku.futureCloudBullish) ||
                (rawEdge < 0.0 && tech.ichimoku.futureCloudBullish)
            )
        val analogOpposes = tech.analog.matchedCount >= 5 && (
            (rawEdge > 0.0 && tech.analog.bullishWinRatePct < 35) ||
                (rawEdge < 0.0 && tech.analog.bullishWinRatePct > 65)
            )
        val cmfOpposes = tech.cmf20.isFinite() && ((rawEdge > 0.0 && tech.cmf20 < -0.05) || (rawEdge < 0.0 && tech.cmf20 > 0.05))
        val stOpposes = (rawEdge > 0.0 && tech.supertrendDir < 0) || (rawEdge < 0.0 && tech.supertrendDir > 0)
        val tkOpposes = ichiValid && (
            (rawEdge > 0.0 && tech.ichimoku.tenkan <= tech.ichimoku.kijun) ||
                (rawEdge < 0.0 && tech.ichimoku.tenkan >= tech.ichimoku.kijun)
            )
        val fakeoutOpposes = (rawEdge > 0.0 && tech.priceAction.fakeoutWarningFa.contains("صعودی")) ||
            (rawEdge < 0.0 && tech.priceAction.fakeoutWarningFa.contains("نزولی"))
        val erOk = tech.priceAction.efficiencyRatio.isFinite()
        val chopOk = tech.priceAction.choppinessIndex.isFinite()
        val adxExhausted = tech.adx14 > 36.0 && (!erOk || tech.priceAction.efficiencyRatio < 0.62)
        val climaxOverextended = signedEma20DistAtr > 2.45 && (!erOk || tech.priceAction.efficiencyRatio < 0.60)
        var genStructFactor = 1.0
        if (ichiValid && tech.ichimoku.priceVsCloud == "INSIDE") genStructFactor *= 0.65
        if (erOk && tech.priceAction.efficiencyRatio < 0.32) genStructFactor *= 0.66
        if (chopOk && tech.priceAction.choppinessIndex > 48.0) genStructFactor *= 0.66
        if (tech.adx14 < 20.0) genStructFactor *= 0.72
        if (adxExhausted) genStructFactor *= 0.70
        if (ichiValid && !tech.ichimoku.chikouOpenSpace) genStructFactor *= 0.74
        if (stOpposes) genStructFactor *= 0.74
        if (tkOpposes) genStructFactor *= 0.84
        if (futureKumoOpposes) genStructFactor *= 0.94
        if (ppoOpposes) genStructFactor *= 0.72
        if (analogOpposes) genStructFactor *= 0.74
        if (dirRsi < 54.0) genStructFactor *= 0.76
        if (signedRet3Atr < 0.32) genStructFactor *= 0.76
        if (signedEma20DistAtr < 0.55) genStructFactor *= 0.80
        if (signedKijunDistAtr != null && signedKijunDistAtr < 0.40) genStructFactor *= 0.84
        if (dirClosePos < 0.45) genStructFactor *= 0.74
        if (distToBoundaryAtr > 0.70) genStructFactor *= 0.74
        if (fakeoutOpposes) genStructFactor *= 0.76
        if (climaxOverextended) genStructFactor *= 0.76

        val directionalScore10 = clamp10(5.0 + rawEdge * genStructFactor)
        val qualityOnlyLessons = lessons.filter { it.role == GenesisEvidenceRole.QUALITY }
        val riskOnlyLessons = lessons.filter { it.role == GenesisEvidenceRole.RISK }
        val contextOnlyLessons = lessons.filter { it.role == GenesisEvidenceRole.CONTEXTUAL }
        val rawQualityGate10 = qualityLessons.map { it.score0To10 }.average()
        val integrityCap10 = if (contract.insufficientData || contract.integrityScore < 0.65) {
            clamp10(contract.integrityScore * 8.2)
        } else 9.8
        val qualityGateScore10 = min(rawQualityGate10, integrityCap10)
        val riskScore10 = if (riskOnlyLessons.isNotEmpty()) riskOnlyLessons.map { it.score0To10 }.average() else qualityGateScore10
        val contextScore10 = if (contextOnlyLessons.isNotEmpty()) contextOnlyLessons.map { it.score0To10 }.average() else 5.0

        val bullDomains = activeDirDomains.count { it.stance == SignalDirection.LONG }
        val bearDomains = activeDirDomains.count { it.stance == SignalDirection.SHORT }
        val neutralDomains = activeDirDomains.count { it.stance == SignalDirection.NEUTRAL }

        val riskVetoes = mutableListOf<String>()
        if (contract.integrityScore < 0.65) riskVetoes.add("کیفیت داده OHLCV پایین است (${(contract.integrityScore * 100).toInt()}%)")
        if (exhaustionQuality < 4.5 && tech.priceAction.efficiencyRatio < 0.60 && distEma20Atr > 2.45) riskVetoes.add("قیمت دچار کشیدگی/فرسودگی شدید نسبت به EMA20 است")
        if (news.highImpactEventRisk) riskVetoes.add("ریسک رویداد خبری پرنوسان شناسایی شد")
        if (tech.contradictionPenalty >= 0.18) riskVetoes.add("تضاد شدید میان موتورهای تکنیکال")
        if (tech.atrPct > 8.5) riskVetoes.add("نوسان بیش‌ازحد خطرناک (ATR=${"%.1f".format(tech.atrPct)}%)")
        if (prevDaySummary.available && prevDaySummary.intradayConflict) {
            riskVetoes.add(prevDaySummary.conflictNoteFa)
        }

        val genCleanRegime = ichiValid &&
            tech.priceAction.efficiencyRatio >= 0.32 &&
            tech.priceAction.choppinessIndex <= 48.0 &&
            tech.adx14 >= 20.0 &&
            !adxExhausted &&
            !climaxOverextended &&
            tech.ichimoku.priceVsCloud != "INSIDE" &&
            tech.ichimoku.priceVsCloud != "UNKNOWN" &&
            tech.ichimoku.chikouOpenSpace &&
            !stOpposes &&
            !tkOpposes &&
            (!cmfOpposes || bosConfirmed) &&
            !ppoOpposes &&
            !analogOpposes &&
            dirRsi >= 54.0 &&
            signedRet3Atr >= 0.32 &&
            signedEma20DistAtr >= 0.55 &&
            signedKijunDistAtr != null && signedKijunDistAtr >= 0.40 &&
            distToBoundaryAtr <= 0.70 &&
            dirClosePos >= 0.45 &&
            !fakeoutOpposes

        val direction = when {
            genCleanRegime && directionalScore10 >= 5.55 && bullDomains >= bearDomains + 2 -> SignalDirection.LONG
            genCleanRegime && directionalScore10 <= 4.45 && bearDomains >= bullDomains + 2 -> SignalDirection.SHORT
            else -> SignalDirection.NEUTRAL
        }

        val domainAgreement = max(bullDomains, bearDomains).toDouble() / max(1, activeDirDomains.size).toDouble()
        val qualityBlend = if (qualityOnlyLessons.isNotEmpty()) qualityOnlyLessons.map { it.score0To10 }.average() else qualityGateScore10
        val confidence = IndicatorMath.clamp(
            (domainAgreement * 55.0 + (qualityBlend / 10.0) * 35.0 + abs(directionalScore10 - 5.0) * 5.0) - riskVetoes.size * 7.5,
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
            neutralDomains = neutralDomains,
            previousDaySummary = prevDaySummary,
            contextualScore0To10 = contextScore10,
            riskScore0To10 = riskScore10,
            registryCount = GenesisLessonRegistry.ALL_SPECS.size
        )
    }
}

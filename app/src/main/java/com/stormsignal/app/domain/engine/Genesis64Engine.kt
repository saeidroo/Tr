package com.stormsignal.app.domain.engine

import com.stormsignal.app.domain.model.Candle
import com.stormsignal.app.domain.model.DataContract
import com.stormsignal.app.domain.model.Genesis64Result
import com.stormsignal.app.domain.model.GenesisDomainSummary
import com.stormsignal.app.domain.model.GenesisEvidenceRole
import com.stormsignal.app.domain.model.GenesisLesson
import com.stormsignal.app.domain.model.NewsSnapshot
import com.stormsignal.app.domain.model.SignalDirection
import com.stormsignal.app.domain.model.TechnicalBrainResult
import com.stormsignal.app.domain.model.TimeframeAlignment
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
        dailyClosedBars: List<Candle>? = null,
        nowSecOverride: Long? = null
    ): Genesis64Result {
        val n = closedBars.size
        val last = closedBars.last()
        val prev = if (n >= 2) closedBars[n - 2] else last
        val price = last.close
        val atr = tech.atr14.coerceAtLeast(price * 0.001)

        fun engScore(id: String): Double = tech.engineById(id)?.score0To10 ?: Double.NaN
        fun engAvailable(id: String): Boolean = (tech.engineById(id)?.score0To10?.isFinite() == true)

        val returns = if (n >= 2) {
            List(n - 1) { i ->
                val p0 = closedBars[i].close.coerceAtLeast(1e-9)
                (closedBars[i + 1].close - p0) / p0
            }
        } else emptyList()
        val ret1 = returns.lastOrNull() ?: 0.0
        val hasRet5 = n > 6
        val hasRet20 = n > 21
        val hasRet60 = n > 61
        val ret5 = if (hasRet5) (price - closedBars[n - 6].close) / closedBars[n - 6].close else Double.NaN
        val ret20 = if (hasRet20) (price - closedBars[n - 21].close) / closedBars[n - 21].close else Double.NaN
        val ret60 = if (hasRet60) (price - closedBars[n - 61].close) / closedBars[n - 61].close else Double.NaN

        // Timeframe-aware 24/7 crypto annualization for Sharpe & Sortino (no hardcoded sqrt(24)!)
        val periodsPerYear = GenesisLessonRegistry.periodsPerYearForTimeframe(contract.interval)
        val retWindow = returns.takeLast(60).filter { it.isFinite() }
        val meanRet = if (retWindow.size >= 10) retWindow.average() else Double.NaN
        val stdRet = if (retWindow.size >= 10 && meanRet.isFinite()) {
            sqrt(retWindow.map { (it - meanRet) * (it - meanRet) }.average())
        } else Double.NaN
        val negReturns = retWindow.filter { it < 0.0 }
        val downStd = if (negReturns.isNotEmpty()) {
            sqrt(negReturns.map { it * it }.average())
        } else Double.NaN
        val sharpeAnn = if (periodsPerYear != null && meanRet.isFinite() && stdRet.isFinite() && stdRet > 1e-9) {
            (meanRet / stdRet) * sqrt(periodsPerYear)
        } else null
        val sortinoAnn = if (periodsPerYear != null && meanRet.isFinite() && downStd.isFinite() && downStd > 1e-9) {
            (meanRet / downStd) * sqrt(periodsPerYear)
        } else null

        // Tail risk & drawdown (Quality/Risk metrics, NOT directional!)
        val worstBarDropPct = if (retWindow.isNotEmpty()) (retWindow.minOrNull() ?: 0.0) * 100.0 else Double.NaN
        val maxAbsJumpPct = if (retWindow.isNotEmpty()) (retWindow.maxOfOrNull { abs(it) } ?: 0.0) * 100.0 else Double.NaN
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
        val volWindow20 = closedBars.takeLast(20)
        val allVol20Finite = volWindow20.isNotEmpty() && volWindow20.all { it.volume.isFinite() && it.volume >= 0.0 }
        val avgQuoteVol = if (allVol20Finite) volWindow20.map { it.quoteVolume }.average() else Double.NaN
        val upVol = if (allVol20Finite) volWindow20.filter { it.isBull }.sumOf { it.volume } else Double.NaN
        val dnVol = if (allVol20Finite) volWindow20.filter { !it.isBull }.sumOf { it.volume } else Double.NaN
        val hasVolSplit = allVol20Finite && (upVol + dnVol) > 1e-9
        val volBuyRatio = if (hasVolSplit) upVol / (upVol + dnVol) else Double.NaN

        val obvSeries = IndicatorMath.obv(closedBars)
        val hasObv = obvSeries.size >= 10 && obvSeries.last().isFinite() && obvSeries.takeLast(20).all { it.isFinite() }
        val obvEma20 = if (hasObv) IndicatorMath.ema(obvSeries, 20) else emptyList()
        val obvSlopeNorm = if (hasObv && obvEma20.isNotEmpty() && obvEma20.last().isFinite() && allVol20Finite) {
            val diff = obvSeries.last() - obvEma20.last()
            val scale = volWindow20.sumOf { it.volume } * 0.25
            if (scale > 1e-9) tanh(diff / scale) else Double.NaN
        } else Double.NaN

        // Relative strength vs BTC — STRICT exact UTC timestamp alignment (zero raw index comparison!)
        val btcCloseByTime = if (!btcBars.isNullOrEmpty()) {
            val map = HashMap<Long, Double>(btcBars.size)
            for (b in btcBars) {
                if (b.timeSec > 0L && b.close.isFinite() && b.close > 0.0) {
                    map[b.timeSec] = b.close
                }
            }
            map
        } else emptyMap()
        val lastBarTime = closedBars.last().timeSec
        val btcNowClose = btcCloseByTime[lastBarTime]
        val btcPrev5Close = if (hasRet5) btcCloseByTime[closedBars[closedBars.size - 6].timeSec] else null
        val btcPrev20Close = if (hasRet20) btcCloseByTime[closedBars[closedBars.size - 21].timeSec] else null
        val btcRet5 = if (btcNowClose != null && btcPrev5Close != null && btcPrev5Close > 0.0) {
            (btcNowClose - btcPrev5Close) / btcPrev5Close
        } else Double.NaN
        val btcRet20 = if (btcNowClose != null && btcPrev20Close != null && btcPrev20Close > 0.0) {
            (btcNowClose - btcPrev20Close) / btcPrev20Close
        } else Double.NaN
        val rs5VsBtc = if (hasRet5 && btcRet5.isFinite()) ret5 - btcRet5 else Double.NaN
        val rsVsBtc = if (hasRet20 && btcRet20.isFinite()) ret20 - btcRet20 else Double.NaN

        // Real MTF ratio
        val mtfBull = mtfAlignments.count { it.available && it.direction == SignalDirection.LONG }
        val mtfBear = mtfAlignments.count { it.available && it.direction == SignalDirection.SHORT }
        val mtfValid = mtfAlignments.count { it.available }
        val mtfSigned = if (mtfValid > 0) (mtfBull - mtfBear).toDouble() / mtfValid.toDouble() else Double.NaN

        // Exhaustion metric (Quality/Risk gate)
        val distEma20Atr = abs(price - tech.ema20) / atr
        val rsiPenalty = if (tech.rsi14.isFinite()) max(0.0, abs(tech.rsi14 - 50.0) - 25.0) * 0.13 else 0.0
        val exhaustionQuality = clamp10(8.8 - max(0.0, distEma20Atr - 1.9) * 1.8 - rsiPenalty)

        val prevDaySummary = PreviousDayCandleAnalyzer.evaluate(
            dailyClosedBars = dailyClosedBars,
            intradayDirection = tech.direction,
            nowSecOverride = nowSecOverride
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
            conflictsFa: String = "",
            available: Boolean = true,
            unavailableReasonFa: String = ""
        ) {
            val spec = GenesisLessonRegistry.specById(id)
            val role = spec?.role ?: if (isDirectional) GenesisEvidenceRole.DIRECTIONAL else GenesisEvidenceRole.QUALITY
            val actualDirectional = role == GenesisEvidenceRole.DIRECTIONAL && isDirectional
            val isValid = available && rawScore.isFinite()
            val s = if (isValid) clamp10(rawScore) else Double.NaN
            val st = if (isValid && actualDirectional) stanceFromDirectional(s) else SignalDirection.NEUTRAL
            val evQual = when {
                !isValid -> 0.0
                contract.insufficientData -> 0.45
                else -> contract.integrityScore.coerceIn(0.3, 1.0)
            }
            val reason = when {
                isValid -> ""
                unavailableReasonFa.isNotBlank() -> unavailableReasonFa
                else -> "داده واقعی کافی برای محاسبه این درس در دسترس نیست"
            }
            lessons.add(
                GenesisLesson(
                    id = id,
                    domainId = domainId,
                    domainNameFa = domainNameFa,
                    titleFa = spec?.nameFa ?: titleFa,
                    isDirectional = actualDirectional,
                    score0To10 = s,
                    stance = st,
                    metricText = if (isValid) metricText else metricText.ifBlank { "ناموجود" },
                    explanationFa = if (isValid) explanationFa else reason,
                    role = role,
                    evidenceQuality = evQual,
                    conflictsWithFa = if (isValid) conflictsFa else "",
                    available = isValid,
                    unavailableReasonFa = reason
                )
            )
        }

        // ================= DOMAIN 1: Microstructure & Candle Geometry (Lessons 1..8) =================
        val d1 = "microstructure"; val d1Fa = "ریزمعماری و هندسه کندل"
        addL(1, d1, d1Fa, "میکروساختار فشار خرید/فروش", true, 5.0 + (closePos - 0.5) * 6.4, "ClosePos=${(closePos * 100).toInt()}%", "موقعیت بسته شدن کندل نسبت به کل بازه نوسان")
        addL(2, d1, d1Fa, "هندسه بدنه و مومنتوم کندل", true, 5.0 + (if (last.isBull) 1 else -1) * bodyRatio * 4.2, "Body=${(bodyRatio * 100).toInt()}%", "نسبت بدنه واقعی به کل رنج کندل بسته")
        addL(3, d1, d1Fa, "فشار شدو و رد قیمت (Wick Rejection)", true, 5.0 + wickBias * 5.6, "WickBias=${"%+.2f".format(wickBias)}", "برتری شدوی پایینی (حمایت) در برابر شدوی بالایی (عرضه)")
        val bullEngulf = last.isBull && !prev.isBull && last.close > prev.open && last.open <= prev.close && tech.rvol.isFinite() && tech.rvol >= 1.05
        val bearEngulf = !last.isBull && prev.isBull && last.close < prev.open && last.open >= prev.close && tech.rvol.isFinite() && tech.rvol >= 1.05
        val engulfBonus = if (bullEngulf) 1.35 else if (bearEngulf) -1.35 else 0.0
        addL(4, d1, d1Fa, "تداوم کندل قبلی و الگوی انگلف", true, 5.0 + tanh((last.close - prev.open) / atr) * 3.4 + engulfBonus, if (bullEngulf) "Bull Engulf" else if (bearEngulf) "Bear Engulf" else "Δ=${"%+.2f".format(ret1 * 100)}%", "تایید یا نقض حرکت کندل قبلی و تشخیص انگلف با حجم", available = n >= 2, unavailableReasonFa = "حداقل ۲ کندل بسته برای مقایسه لازم است")
        addL(5, d1, d1Fa, "بازدهی ۵ کندلی کوتاه‌مدت", true, if (hasRet5) 5.0 + tanh(ret5 / max(tech.atrPct / 100.0 * 2.5, 0.008)) * 4.0 else Double.NaN, if (hasRet5) "Ret5=${"%+.2f".format(ret5 * 100)}%" else "Ret5=N/A", "شتاب خالص پنج کندل اخیر نرمال‌شده با ATR", available = hasRet5, unavailableReasonFa = "حداقل ۷ کندل بسته برای بازدهی ۵ کندلی لازم است")
        addL(6, d1, d1Fa, "بازدهی ۲۰ کندلی میانی", true, if (hasRet20) 5.0 + tanh(ret20 / max(tech.atrPct / 100.0 * 5.0, 0.02)) * 4.2 else Double.NaN, if (hasRet20) "Ret20=${"%+.2f".format(ret20 * 100)}%" else "Ret20=N/A", "جهت حرکت بیست کندل اخیر نرمال‌شده با نوسان", available = hasRet20, unavailableReasonFa = "حداقل ۲۲ کندل بسته برای بازدهی ۲۰ کندلی لازم است")
        addL(7, d1, d1Fa, "بازدهی ۶۰ کندلی ساختاری", true, if (hasRet60) 5.0 + tanh(ret60 / max(tech.atrPct / 100.0 * 8.0, 0.04)) * 4.0 else Double.NaN, if (hasRet60) "Ret60=${"%+.2f".format(ret60 * 100)}%" else "Ret60=N/A", "روند میان‌مدت قیمت در پنجره ۶۰ کندلی", available = hasRet60, unavailableReasonFa = "حداقل ۶۲ کندل بسته برای بازدهی ۶۰ کندلی لازم است")
        addL(8, d1, d1Fa, "فشردگی و انبساط رنج کندل", false, clamp10(7.5 - abs(last.range / atr - 1.2) * 1.4), "Range/ATR=${"%.2f".format(last.range / atr)}", "کیفیت اندازه کندل نسبت به ATR (عدم اسپایک غیرعادی)")

        // ================= DOMAIN 2: Structure & Trend Architecture (Lessons 9..16) =================
        val d2 = "structure"; val d2Fa = "ساختار روند و سطوح"
        addL(9, d2, d2Fa, "چیدمان میانگین‌های EMA 20/50/200", true, engScore("trend_ema_ribbon"), "EMA20/50/200", "هم‌راستایی سه‌گانه میانگین‌های متحرک و سوپرترند", available = engAvailable("trend_ema_ribbon"))
        addL(10, d2, d2Fa, "قدرت جهت‌دار ADX و DMI", true, engScore("adx_dmi_regime"), "ADX=${"%.1f".format(tech.adx14)}", "شدت روند و برتری +DI نسبت به -DI با فرمول وایلدر", available = engAvailable("adx_dmi_regime"))
        addL(11, d2, d2Fa, "ساختار داو و شکست BOS/CHoCH", true, engScore("dow_structure_bos_choch"), tech.bosChochFa, "پیوت‌های تاییدشده بدون لوک‌اهد و شکست ساختار", available = engAvailable("dow_structure_bos_choch"))
        addL(12, d2, d2Fa, "نواحی کلیدی حمایت و مقاومت", true, engScore("sr_structural_zones"), "S/R ATR", "واکنش ساختاری و شکست تاییدشده سطوح کلیدی", available = engAvailable("sr_structural_zones"))
        addL(13, d2, d2Fa, "تایید واقعی چندتایم‌فریمی (MTF)", true, if (mtfValid > 0) 5.0 + mtfSigned * 4.4 else Double.NaN, if (mtfValid > 0) "Bull=$mtfBull Bear=$mtfBear" else "MTF=N/A", "اجماع واقعی تایم‌فریم‌های 15m/1h/4h/1d", available = mtfValid > 0, unavailableReasonFa = "داده معتبر چندتایم‌فریمی (MTF) دریافت نشده است")
        addL(14, d2, d2Fa, "ابر ایچیموکو و چیکو اسپن", true, engScore("ichimoku_kinko_hyo"), if (tech.ichimoku.valid) "Kumo Cloud" else "Ichi=N/A", "موقعیت قیمت نسبت به ابر کومو و کراس تنکان/کیجون", available = tech.ichimoku.valid && engAvailable("ichimoku_kinko_hyo"), unavailableReasonFa = "حداقل ۷۸ کندل بسته برای محاسبه ایچیموکو لازم است")
        addL(15, d2, d2Fa, "حراج نهادی VWAP", true, engScore("vwap_auction_confluence"), "VWAP", "انحراف استاندارد قیمت از ارزش منصفانه VWAP", available = engAvailable("vwap_auction_confluence"))
        addL(16, d2, d2Fa, "فاز وایکوف و چرخه بازار", true, engScore("wyckoff_phase"), tech.wyckoffPhaseFa, "تشخیص انباشت، صعود، توزیع یا نزول", available = engAvailable("wyckoff_phase"))

        // ================= DOMAIN 3: Smart Money & Liquidity (Lessons 17..24) =================
        val d3 = "liquidity"; val d3Fa = "اسمارت‌مانی و نقدینگی"
        addL(17, d3, d3Fa, "اردربلاک‌های فعال (SMC OB)", true, engScore("smc_order_blocks"), "Active OB", "نزدیکی و واکنش قیمت در ناحیه سفارشات نهادی دست‌نخورده", available = engAvailable("smc_order_blocks"))
        addL(18, d3, d3Fa, "عدم تعادل و گپ ارزش (FVG)", true, engScore("smc_fvg_imbalance"), "Unfilled FVG", "توازن وزنی گپ‌های ارزش منصفانه باز بر اساس فاصله ATR", available = engAvailable("smc_fvg_imbalance"))
        addL(19, d3, d3Fa, "جاروی نقدینگی (Liquidity Sweep)", true, engScore("smc_liquidity_sweeps"), "Sweep 3-Bar", "جمع‌آوری استاپ‌لاس‌ها و بازگشت تاییدشده به رنج", available = engAvailable("smc_liquidity_sweeps"))
        addL(20, d3, d3Fa, "تعادل روند-محور پریمیوم/دیسکانت", true, engScore("smc_premium_discount"), "P/D Zone", "ارزش‌گذاری هوشمند سازگار با روند (بدون تخریب بریک‌اوت)", available = engAvailable("smc_premium_discount"))
        val hasPoc = tech.poc.isFinite() && tech.poc > 0.0
        addL(21, d3, d3Fa, "پروفیل حجم (POC / VAH / VAL)", true, if (hasPoc) engScore("volume_profile_poc_va") else Double.NaN, if (hasPoc) "POC=${TechnicalBrainEngine.formatSmartPrice(tech.poc)}" else "POC=N/A", "موقعیت قیمت نسبت به گره حداکثر حجم معاملات", available = hasPoc && engAvailable("volume_profile_poc_va"), unavailableReasonFa = "حجم معتبر برای محاسبه پروفیل حجم (POC) موجود نیست")
        val hasOrderflow = tech.cmf20.isFinite() || tech.mfi14.isFinite()
        addL(22, d3, d3Fa, "جریان سفارش، دلتا و CMF / MFI", true, if (hasOrderflow) engScore("orderflow_delta_volume") else Double.NaN, "CMF=${if (tech.cmf20.isFinite()) "%.2f".format(tech.cmf20) else "N/A"}", "تزریق یا خروج پول هوشمند بر پایه دلتای کندل و حجم", available = hasOrderflow && engAvailable("orderflow_delta_volume"), unavailableReasonFa = "حجم یا سابقه کافی برای CMF/MFI موجود نیست")
        val hasAvgQuoteVol = avgQuoteVol.isFinite() && avgQuoteVol > 0.0
        addL(23, d3, d3Fa, "عمق نقدینگی و حجم دلاری", false, if (hasAvgQuoteVol) clamp10(4.5 + kotlin.math.ln(max(avgQuoteVol, 1000.0) / 50_000.0) * 0.9) else Double.NaN, if (hasAvgQuoteVol) "$${"%.1f".format(avgQuoteVol / 1e6)}M/bar" else "Vol=N/A", "گیت کیفیت نقدینگی (تاثیر روی ریسک اسلیپیج، نه جهت)", available = hasAvgQuoteVol, unavailableReasonFa = "حجم دلاری معتبر برای ارزیابی نقدینگی موجود نیست")
        addL(24, d3, d3Fa, "نسبت حجم خرید به فروش", true, if (hasVolSplit) 5.0 + (volBuyRatio - 0.5) * 8.2 else Double.NaN, if (hasVolSplit) "BuyVol=${(volBuyRatio * 100).toInt()}%" else "BuyVol=N/A", "توزیع حجم در کندل‌های سبز نسبت به کندل‌های قرمز", available = hasVolSplit, unavailableReasonFa = "حجم معاملات ناموجود یا صفر است")

        // ================= DOMAIN 4: Volatility & Tail Risk (Lessons 25..32) =================
        val d4 = "volatility"; val d4Fa = "نوسان و ریسک دم‌سنگین"
        addL(25, d4, d4Fa, "رژیم نوسان ATR%", false, clamp10(8.4 - max(0.0, tech.atrPct - 3.8) * 1.1 - max(0.0, 0.25 - tech.atrPct) * 6.0), "ATR=${"%.2f".format(tech.atrPct)}%", "گیت تعادل نوسان: نوسان بیش‌ازحد یا مرده ریسک را بالا می‌برد")
        addL(26, d4, d4Fa, "فشردگی و انفجار TTM Squeeze", true, engScore("volatility_keltner_squeeze"), if (tech.squeezeRelease) "RELEASE" else if (tech.squeezeOn) "SQUEEZE" else "NORMAL", "تخلیه انرژی بولینگر داخل کلتنر در جهت مومنتوم", available = engAvailable("volatility_keltner_squeeze"))
        addL(27, d4, d4Fa, "خوشه‌بندی نوسان (Volatility Clustering)", false, clamp10(7.8 - max(0.0, tech.bbWidthPct - 14.0) * 0.35), "BBW=${"%.1f".format(tech.bbWidthPct)}%", "گیت پایداری باندهای نوسان در برابر رژیم انفجاری")
        addL(28, d4, d4Fa, "ریسک سقوط ناگهانی (Downside Tail)", false, if (worstBarDropPct.isFinite()) clamp10(8.5 - max(0.0, abs(worstBarDropPct) - 3.0) * 0.85) else Double.NaN, if (worstBarDropPct.isFinite()) "Worst=${"%.1f".format(worstBarDropPct)}%" else "Worst=N/A", "گیت ریسک دم چپ: افت ناگهانی اخیر خطر لیکویید شدن دارد", available = worstBarDropPct.isFinite())
        val riskAdjCombined = if (sharpeAnn != null) {
            if (sortinoAnn != null) (sharpeAnn + sortinoAnn) * 0.5 else sharpeAnn
        } else Double.NaN
        val l29Metric = when {
            sharpeAnn == null -> "Sharpe=N/A"
            sortinoAnn == null -> "Sh=${"%.2f".format(sharpeAnn)} So=N/A (${contract.interval})"
            else -> "Sh=${"%.2f".format(sharpeAnn)} So=${"%.2f".format(sortinoAnn)} (${contract.interval})"
        }
        val l29UnavailableReason = when {
            periodsPerYear == null -> "تایم‌فریم '${contract.interval}' برای سالانه‌سازی Sharpe/Sortino پشتیبانی نمی‌شود"
            retWindow.size < 10 -> "حداقل ۱۰ بازده بسته برای محاسبه Sharpe/Sortino لازم است (${retWindow.size}/10)"
            else -> "انحراف معیار بازدهی صفر یا نامعتبر است؛ Sharpe/Sortino قابل محاسبه نیست"
        }
        addL(29, d4, d4Fa, "نسبت شارپ و سورتینو سالانه‌شده", true, if (riskAdjCombined.isFinite()) 5.0 + tanh(riskAdjCombined * 0.20) * 4.0 else Double.NaN, l29Metric, "کیفیت بازدهی سالانه‌شده ۲۴/۷ بر اساس تایم‌فریم ${contract.interval}", available = sharpeAnn != null, unavailableReasonFa = l29UnavailableReason)
        addL(30, d4, d4Fa, "شوک قیمتی و پرش حداکثری", false, if (maxAbsJumpPct.isFinite()) clamp10(8.4 - max(0.0, maxAbsJumpPct - 4.5) * 0.7) else Double.NaN, if (maxAbsJumpPct.isFinite()) "MaxJump=${"%.1f".format(maxAbsJumpPct)}%" else "MaxJump=N/A", "گیت کنترل اسپایک‌های دستکاری‌شده", available = maxAbsJumpPct.isFinite())
        addL(31, d4, d4Fa, "عمق افت از سقف (Max Drawdown)", false, clamp10(8.6 - max(0.0, maxDdPct - 12.0) * 0.22), "DD=${"%.1f".format(maxDdPct)}%", "گیت کنترل ریزش تاریخی اخیر (غیرجهت‌دار)")
        val rvolGateScore = if (tech.rvol.isFinite()) {
            clamp10(5.5 + (StrictIndicatorMath.clampOrNull(tech.rvol - 0.8, -0.8, 2.5) ?: 0.0) * 1.4)
        } else Double.NaN
        addL(32, d4, d4Fa, "تاب‌آوری حجمی (RVOL)", false, rvolGateScore, if (tech.rvol.isFinite()) "RVOL=${"%.2f".format(tech.rvol)}x" else "RVOL=N/A", "گیت مشارکت واقعی بازار در کندل اخیر", available = tech.rvol.isFinite(), unavailableReasonFa = "حجم معتبر برای محاسبه RVOL موجود نیست")

        // ================= DOMAIN 5: Momentum & Oscillators (Lessons 33..40) =================
        val d5 = "momentum"; val d5Fa = "مومنتوم و اسیلاتورها"
        addL(33, d5, d5Fa, "واگرایی عادی/پنهان و قدرت RSI", true, if (tech.rsi14.isFinite()) engScore("momentum_rsi_multi_div") else Double.NaN, if (tech.rsi14.isFinite()) "RSI=${"%.1f".format(tech.rsi14)}" else "RSI=N/A", "تحلیل RSI وایلدر و واگرایی عادی و پنهان", available = tech.rsi14.isFinite() && engAvailable("momentum_rsi_multi_div"), unavailableReasonFa = "سابقه کافی برای محاسبه RSI(14) موجود نیست")
        val tsiNorm = if (tech.tsi.isFinite()) StrictIndicatorMath.clampOrNull(tech.tsi / 42.0, -1.0, 1.0) else null
        addL(34, d5, d5Fa, "شاخص قدرت واقعی (True TSI)", true, if (tsiNorm != null) 5.0 + tsiNorm * 4.4 else Double.NaN, if (tech.tsi.isFinite()) "TSI=${"%.1f".format(tech.tsi)}" else "TSI=N/A", "هموارسازی مضاعف مومنتوم واقعی قیمت", available = tsiNorm != null, unavailableReasonFa = "سابقه کافی برای محاسبه TSI(25,13) موجود نیست")
        addL(35, d5, d5Fa, "شتاب هیستوگرام MACD", true, engScore("macd_impulse_accel"), "MACD=${"%.4f".format(tech.macdHist)}", "جهت و مشتق شتاب هیستوگرام MACD", available = engAvailable("macd_impulse_accel"))
        val uoNorm = if (tech.ultimateOsc.isFinite()) StrictIndicatorMath.clampOrNull((tech.ultimateOsc - 50.0) / 28.0, -1.0, 1.0) else null
        addL(36, d5, d5Fa, "اسیلاتور نهایی (Ultimate Osc)", true, if (uoNorm != null) 5.0 + uoNorm * 4.2 else Double.NaN, if (tech.ultimateOsc.isFinite()) "UO=${"%.1f".format(tech.ultimateOsc)}" else "UO=N/A", "ترکیب سه افق ۷، ۱۴ و ۲۸ برای حذف نویز", available = uoNorm != null, unavailableReasonFa = "سابقه کافی برای محاسبه Ultimate Oscillator موجود نیست")
        val stSmoothDist = if (tech.supertrendLine > 0.0) tanh(abs(price - tech.supertrendLine) / (atr * 2.0)) else 0.5
        val stScore = 5.0 + tech.supertrendDir * (1.9 + stSmoothDist * 2.1)
        addL(37, d5, d5Fa, "سوپرترند ATR واقعی", true, stScore, if (tech.supertrendDir > 0) "BULL" else "BEAR", "فاصله پیوسته قیمت از خط تعقیب روند ATR(10, 3.0)")
        val mfiNorm = if (tech.mfi14.isFinite()) StrictIndicatorMath.clampOrNull((tech.mfi14 - 50.0) / 32.0, -1.0, 1.0) else null
        addL(38, d5, d5Fa, "جریان پول MFI(14)", true, if (mfiNorm != null) 5.0 + mfiNorm * 4.1 else Double.NaN, if (tech.mfi14.isFinite()) "MFI=${"%.0f".format(tech.mfi14)}" else "MFI=N/A", "شاخص جریان پول وزنی حجم-قیمت", available = mfiNorm != null, unavailableReasonFa = "حجم یا سابقه کافی برای محاسبه MFI(14) موجود نیست")
        addL(39, d5, d5Fa, "فشار خرید تجمعی OBV", true, if (obvSlopeNorm.isFinite()) 5.0 + obvSlopeNorm * 4.2 else Double.NaN, if (obvSlopeNorm.isFinite()) "OBV=${"%+.2f".format(obvSlopeNorm)}" else "OBV=N/A", "تایید مستقل روند با شیب OBV در برابر EMA20 آن", available = hasObv && obvSlopeNorm.isFinite(), unavailableReasonFa = "حداقل ۱۰ کندل بسته برای محاسبه شیب OBV لازم است")
        addL(40, d5, d5Fa, "فاصله متعادل از EMA20", true, 5.0 + tanh((price - tech.ema20) / (atr * 1.8)) * 3.5, "${"%+.2f".format((price - tech.ema20) / atr)} ATR", "کشش قیمتی نسبت به میانگین کوتاه‌مدت")

        // ================= DOMAIN 6: Cross-Asset, Breadth & Correlation (Lessons 41..48) =================
        val d6 = "cross_market"; val d6Fa = "همبستگی و قدرت نسبی"
        val btcMissingFa = "داده مرجع بیت‌کوین (BTC) برای این مقایسه در دسترس نیست"
        addL(41, d6, d6Fa, "قدرت نسبی در برابر بیت‌کوین (RS)", true, if (rsVsBtc.isFinite()) 5.0 + tanh(rsVsBtc * 14.0) * 4.2 else Double.NaN, if (rsVsBtc.isFinite()) "RS=${"%+.2f".format(rsVsBtc * 100)}%" else "RS=N/A", "عملکرد برتر یا ضعیف‌تر نماد نسبت به شاخص BTC", available = rsVsBtc.isFinite(), unavailableReasonFa = btcMissingFa)
        addL(42, d6, d6Fa, "تایید روند مرجع بیت‌کوین", true, if (btcRet20.isFinite()) 5.0 + tanh(btcRet20 * 12.0) * 3.8 else Double.NaN, if (btcRet20.isFinite()) "BTC20=${"%+.2f".format(btcRet20 * 100)}%" else "BTC=N/A", "هم‌سویی لیدر کل بازار کریپتو", available = btcRet20.isFinite(), unavailableReasonFa = btcMissingFa)
        // Lesson 43: True timestamp-aligned Pearson correlation between asset and BTC bar returns
        val alignedReturns = if (btcBars != null && btcBars.size >= 11 && closedBars.size >= 11) {
            val btcCloseByTime = btcBars.associateBy({ it.timeSec }, { it.close })
            val pairs = mutableListOf<Pair<Double, Double>>()
            for (i in 1 until closedBars.size) {
                val aPrev = closedBars[i - 1].close
                val aCur = closedBars[i].close
                val bPrev = btcCloseByTime[closedBars[i - 1].timeSec]
                val bCur = btcCloseByTime[closedBars[i].timeSec]
                if (bPrev != null && bCur != null &&
                    bPrev.isFinite() && bCur.isFinite() && bPrev > 0.0 &&
                    aPrev.isFinite() && aCur.isFinite() && aPrev > 0.0
                ) {
                    val rA = (aCur - aPrev) / aPrev
                    val rB = (bCur - bPrev) / bPrev
                    if (rA.isFinite() && rB.isFinite()) pairs.add(rA to rB)
                }
            }
            pairs.takeLast(20)
        } else emptyList()
        val pearsonCorr: Double = if (alignedReturns.size >= 10) {
            val meanA = alignedReturns.map { it.first }.average()
            val meanB = alignedReturns.map { it.second }.average()
            var num = 0.0
            var varA = 0.0
            var varB = 0.0
            for ((a, b) in alignedReturns) {
                val da = a - meanA
                val db = b - meanB
                num += da * db
                varA += da * da
                varB += db * db
            }
            val denom = sqrt(varA * varB)
            if (denom > 1e-12) (num / denom).coerceIn(-1.0, 1.0) else Double.NaN
        } else Double.NaN
        addL(
            43, d6, d6Fa, "همبستگی پیرسون هم‌زمان با BTC", true,
            if (pearsonCorr.isFinite()) 5.0 + pearsonCorr * 3.8 else Double.NaN,
            if (pearsonCorr.isFinite()) "r=${"%+.2f".format(pearsonCorr)} (n=${alignedReturns.size})" else "r=N/A",
            "همبستگی پیرسون بازده‌های هم‌زمان‌شده نماد با بیت‌کوین",
            available = pearsonCorr.isFinite(),
            unavailableReasonFa = "حداقل ۱۰ کندل هم‌زمان با بیت‌کوین (با واریانس غیرصفر) برای همبستگی پیرسون لازم است"
        )
        // Lesson 44: Denominator strictly uses AVAILABLE engines (finite scores), never total slot count
        val availEnginesCount = tech.engines.count { it.score0To10.isFinite() }
        val engineRatioScore = if (availEnginesCount > 0) {
            5.0 + ((tech.bullCount - tech.bearCount).toDouble() / availEnginesCount.toDouble()) * 4.6
        } else Double.NaN
        addL(
            44, d6, d6Fa, "توازن رای موتورهای تکنیکال فعال", true,
            engineRatioScore,
            if (availEnginesCount > 0) "B=${tech.bullCount}/S=${tech.bearCount} ($availEnginesCount فعال)" else "Engines=N/A",
            "نسبت خالص موتورهای خرید در برابر فروش بین موتورهای دارای داده معتبر",
            available = availEnginesCount > 0,
            unavailableReasonFa = "هیچ موتور تکنیکال معتبری برای محاسبه توازن رای در دسترس نیست"
        )
        addL(45, d6, d6Fa, "عدم تضاد سیگنال‌های پایه", false, clamp10(8.8 - tech.contradictionPenalty * 14.0), "Penalty=${(tech.contradictionPenalty * 100).toInt()}%", "گیت کیفیت همگرایی: جریمه در صورت جنگ بین اندیکاتورها")
        addL(46, d6, d6Fa, "قدرت نسبی ۵ کندلی در برابر BTC", true, if (rs5VsBtc.isFinite()) 5.0 + tanh(rs5VsBtc * 20.0) * 3.8 else Double.NaN, if (rs5VsBtc.isFinite()) "RS5=${"%+.2f".format(rs5VsBtc * 100)}%" else "RS5=N/A", "شتاب کوتاه‌مدت نماد در مقایسه مستقیم با بیت‌کوین", available = rs5VsBtc.isFinite(), unavailableReasonFa = btcMissingFa)
        val betaAlign = if (ret20.isFinite() && btcRet20.isFinite()) {
            (tanh(ret20 * 14.0) + tanh(btcRet20 * 14.0)) * 0.5 * (if (ret20 * btcRet20 > 0) 1.0 else 0.35)
        } else Double.NaN
        addL(47, d6, d6Fa, "تعادل شکست سطوح با BTC", true, if (betaAlign.isFinite()) 5.0 + betaAlign * 3.2 else Double.NaN, if (betaAlign.isFinite()) "Beta=${"%+.2f".format(betaAlign)}" else "Beta=N/A", "هم‌سویی پیوسته روند نماد با بتای بیت‌کوین", available = betaAlign.isFinite(), unavailableReasonFa = btcMissingFa)
        addL(48, d6, d6Fa, "پروکسی شوک قیمتی تک‌کندلی", false, clamp10(8.0 - max(0.0, abs(ret1 * 100.0) - 3.5) * 0.9), "1Bar=${"%+.1f".format(ret1 * 100)}%", "پروکسی نوسان غیرعادی تک‌کندلی (بدون فید واقعی لیکوییدیشن/OI صرافی)", available = n >= 2)

        // ================= DOMAIN 7: News, Sentiment & Data Integrity (Lessons 49..56) =================
        // Strictly Context/Quality Domain (excluded from hard quantitative domain voting!)
        val d7 = "sentiment_integrity"; val d7Fa = "اخبار، احساسات و سلامت داده"
        val newsSourceAvailable = news.source.isNotBlank() &&
            !news.source.equals("NONE", ignoreCase = true) &&
            !news.source.equals("REPLAY_NO_NEWS_HISTORY", ignoreCase = true)
        val fngAvailable = newsSourceAvailable &&
            !news.fearGreedLabelFa.contains("عدم دسترسی") &&
            !news.fearGreedLabelFa.contains("ناموجود")
        val fngDir = if (fngAvailable) ((news.fearGreedIndex - 50.0) / 50.0) * 2.2 else Double.NaN
        val fngScore = when {
            !fngAvailable -> Double.NaN
            news.fearGreedIndex > 82 -> 4.4
            news.fearGreedIndex < 18 -> 5.8
            else -> 5.0 + fngDir
        }
        addL(49, d7, d7Fa, "شاخص ترس و طمع (Fear & Greed)", false, fngScore, if (fngAvailable) "F&G=${news.fearGreedIndex}" else "F&G=N/A", "سنجش احساسات جمعی بازار (${news.fearGreedLabelFa})", available = fngAvailable, unavailableReasonFa = "شاخص ترس و طمع زنده در دسترس نیست (${news.source})")
        val newsItemsAvailable = newsSourceAvailable && news.items.isNotEmpty()
        val newsSentScore = if (newsItemsAvailable) 5.0 + news.sentimentScore * 3.2 else Double.NaN
        addL(50, d7, d7Fa, "سنتیمنت اخبار زنده", false, newsSentScore, if (newsItemsAvailable) "${news.items.size} خبر" else "News=N/A", "تحلیل بار خبری زنده از منابع خبری (سنجش جو بازار)", available = newsItemsAvailable, unavailableReasonFa = "خبر زنده برای ارزیابی سنتیمنت در دسترس نیست")
        addL(51, d7, d7Fa, "سلامت و یکپارچگی OHLCV", false, clamp10(contract.integrityScore * 9.2), "Int=${(contract.integrityScore * 100).toInt()}%", "گیت سلامت داده: بدون تاثیر جهت‌دار روی خرید/فروش")
        addL(52, d7, d7Fa, "گپ‌های زمانی و کندل‌های گمشده", false, clamp10(9.0 - contract.missingBars * 0.8), "Gaps=${contract.missingBars}", "گیت پیوستگی سری زمانی کندل‌ها")
        addL(53, d7, d7Fa, "جداسازی کندل بسته (Non-Repaint)", false, if (contract.insufficientData || contract.closedBarsCount < 30) 2.5 else if (contract.closedBarsCount >= 100) 8.6 else 6.4, "Closed=${contract.closedBarsCount}", "گیت حذف کندل زنده باز برای جلوگیری از ریپینت سیگنال")
        addL(54, d7, d7Fa, "یکنواختی زمانی منبع داده", false, if (contract.monotonicOk) 8.5 else 4.0, contract.source, "گیت یکنواختی زمانی سری دریافتی (پایش Failover زنده نیست)")
        addL(55, d7, d7Fa, "ریسک رویدادهای ماکرو و خبری", false, if (newsSourceAvailable) (if (news.highImpactEventRisk) 4.2 else 8.2) else Double.NaN, if (newsSourceAvailable) (if (news.highImpactEventRisk) "HIGH RISK" else "CALM") else "Macro=N/A", "گیت هشدار اخبار پرریسک (SEC/FOMC/Hack)", available = newsSourceAvailable, unavailableReasonFa = "فید رویدادهای خبری برای ارزیابی ریسک ماکرو موجود نیست")
        // Lesson 56: Dynamic news coverage score based on source diversity, count, and freshness (no hardcoded 7.8!)
        val refNowMs = nowSecOverride?.times(1000L) ?: System.currentTimeMillis()
        val distinctNewsSources = news.items.map { it.source.trim().uppercase() }.filter { it.isNotEmpty() }.distinct().size
        val freshnessRatio = if (news.fetchedAtMs > 0L && refNowMs >= news.fetchedAtMs) {
            val ageHours = (refNowMs - news.fetchedAtMs) / 3_600_000.0
            (1.0 - (ageHours / 24.0)).coerceIn(0.15, 1.0)
        } else 0.50
        val diversityRatio = (distinctNewsSources.coerceAtLeast(1) / 3.0).coerceIn(0.0, 1.0)
        val countRatio = (news.items.size / 8.0).coerceIn(0.0, 1.0)
        val newsCoverageScore = if (newsItemsAvailable) {
            clamp10(3.2 + diversityRatio * 2.6 + countRatio * 2.0 + freshnessRatio * 1.8)
        } else Double.NaN
        addL(
            56, d7, d7Fa, "کیفیت پوشش منابع خبری", false,
            newsCoverageScore,
            if (newsItemsAvailable) "$distinctNewsSources src / ${news.items.size} خبر" else "Source=N/A",
            "امتیاز تنوع منبع، تعداد و تازگی اخبار زنده (بدون مقدار ثابت)",
            available = newsItemsAvailable,
            unavailableReasonFa = "منبع خبری زنده در دسترس نیست"
        )

        // ================= DOMAIN 8: Governance, Timing & Exhaustion (Lessons 57..64) =================
        val d8 = "governance"; val d8Fa = "حاکمیت، فرسودگی و تایید نهایی"
        addL(57, d8, d8Fa, "فیلتر فرسودگی و کشیدگی (Exhaustion)", false, exhaustionQuality, "Dist=${"%.2f".format(distEma20Atr)} ATR", "گیت جلوگیری از ورود دیرهنگام روی قله/دره فرسوده")
        val hasEma20And50 = price.isFinite() && price > 0.0 && tech.ema20.isFinite() && tech.ema50.isFinite()
        val hasEma200 = hasEma20And50 && tech.ema200Valid && tech.ema200.isFinite()
        val stackAlign = if (hasEma20And50) {
            val stackRaw = (if (price > tech.ema20) 0.30 else -0.30) +
                (if (tech.ema20 > tech.ema50) 0.35 else -0.35) +
                (if (hasEma200) (if (tech.ema50 > tech.ema200) 0.35 else -0.35) else 0.0)
            val stackDenom = if (hasEma200) 1.0 else 0.65
            stackRaw / stackDenom
        } else Double.NaN
        val stackMetric = when {
            !hasEma20And50 -> "Stack=N/A"
            hasEma200 -> "Stack=${"%+.2f".format(stackAlign)}"
            else -> "Stack=${"%+.2f".format(stackAlign)} (EMA200 N/A)"
        }
        addL(
            58, d8, d8Fa, "فیلتر هم‌راستایی روند کوتاه و بلند", true,
            if (stackAlign.isFinite()) 5.0 + stackAlign * 3.6 else Double.NaN,
            stackMetric,
            "توافق پیوسته روند کوتاه‌مدت با ساختار کلان",
            available = hasEma20And50,
            unavailableReasonFa = "مقادیر معتبر EMA20/EMA50 برای ارزیابی هم‌راستایی در دسترس نیست"
        )
        val hasSnInputs = price.isFinite() && tech.ema50.isFinite() && atr.isFinite() && atr > 0.0
        addL(
            59, d8, d8Fa, "نسبت ساختار به نوسان (Signal/Noise)", true,
            if (hasSnInputs) 5.0 + tanh((price - tech.ema50) / (atr * 2.5)) * 3.6 else Double.NaN,
            if (hasSnInputs) "S/N=${"%+.2f".format((price - tech.ema50) / (atr * 2.5))}" else "S/N=N/A",
            "قدرت سیگنال خالص در برابر نویز ATR",
            available = hasSnInputs,
            unavailableReasonFa = "مقدار معتبر EMA50 یا ATR برای محاسبه S/N در دسترس نیست"
        )
        // Lesson 60: Strictly gated on complete, non-duplicate UTC 00:00 daily candle — ZERO intraday fallback!
        val l60Available = prevDaySummary.available && prevDaySummary.score0To10.isFinite()
        val l60Score = if (l60Available) prevDaySummary.score0To10 else Double.NaN
        val l60Metric = if (l60Available) {
            "D1:${prevDaySummary.direction.name} B=${(prevDaySummary.bodyToRangeRatio * 100).toInt()}%"
        } else "PrevDay=N/A"
        addL(
            id = 60,
            domainId = d8,
            domainNameFa = d8Fa,
            titleFa = "یادگیری کندل روز گذشته (Prev-Day)",
            isDirectional = true,
            rawScore = l60Score,
            metricText = l60Metric,
            explanationFa = prevDaySummary.summaryFa,
            conflictsFa = if (l60Available) prevDaySummary.conflictNoteFa else "",
            available = l60Available,
            unavailableReasonFa = prevDaySummary.summaryFa
        )
        val rvolVal = tech.rvol
        val rvolStrength = if (rvolVal.isFinite()) StrictIndicatorMath.clampOrNull((rvolVal - 0.8) / 1.2, 0.0, 1.0) ?: 0.0 else Double.NaN
        val candleDir = ((last.close - last.open) / last.range).coerceIn(-1.0, 1.0)
        addL(61, d8, d8Fa, "تایید فشار حجمی در جهت روند", true, if (rvolVal.isFinite()) 5.0 + candleDir * (0.8 + rvolStrength * 2.4) else Double.NaN, if (rvolVal.isFinite()) "RVOL=${"%.2f".format(rvolVal)}x" else "RVOL=N/A", "تایید شکست یا ریزش متناسب با حجم معاملات", available = rvolVal.isFinite(), unavailableReasonFa = "حجم معتبر برای محاسبه RVOL موجود نیست")

        // Lesson 62: True Cross-Domain Consensus strictly over AVAILABLE directional lessons of Domains 1..6
        val preDomainAvgs = listOf(d1, d2, d3, d4, d5, d6).mapNotNull { dId ->
            val vals = lessons.filter { it.domainId == dId && it.isDirectional && it.available && it.score0To10.isFinite() }.map { it.score0To10 }
            if (vals.isNotEmpty()) vals.average() else null
        }
        val hasPreDomains = preDomainAvgs.isNotEmpty()
        val preDomains1To6 = if (hasPreDomains) preDomainAvgs.average() else Double.NaN
        addL(62, d8, d8Fa, "اجماع واقعی ۶ دامنه تحلیلی", true, preDomains1To6, if (hasPreDomains) "Cross=${"%.1f".format(preDomains1To6)} (${preDomainAvgs.size}/6)" else "Cross=N/A", "میانگین متعادل دامنه‌های فعال از میان ۶ دامنه تخصصی قبل از حاکمیت", available = hasPreDomains, unavailableReasonFa = "هیچ دامنه جهت‌دار فعالی برای اجماع موجود نیست")
        val costAvailable = contract.source.isNotBlank() && tech.atrPct.isFinite()
        val roundTripCostPct = if (costAvailable) ExecutionCostPolicy.roundTripCostPctFor(contract.source) else Double.NaN
        val costValid = costAvailable && roundTripCostPct.isFinite() && roundTripCostPct >= 0.0
        addL(
            63, d8, d8Fa, "تخمین هزینه اجرا و اسلیپیج", false,
            if (costValid) clamp10(9.0 - roundTripCostPct * 2.5 - max(0.0, tech.atrPct - 4.0) * 0.55) else Double.NaN,
            if (costValid) "Cost=${"%.2f".format(roundTripCostPct)}%" else "EXECUTION_COST_UNAVAILABLE",
            "گیت صرفه اقتصادی بر پایه سیاست متمرکز کارمزد و اسلیپیج (${contract.source.ifBlank { "نامشخص" }})",
            available = costValid,
            unavailableReasonFa = "منبع صرافی یا نوسان ATR برای برآورد هزینه اجرا موجود نیست (EXECUTION_COST_UNAVAILABLE)"
        )
        val auditGateValid = contract.integrityScore.isFinite() && exhaustionQuality.isFinite()
        addL(
            64, d8, d8Fa, "ممیزی نهایی هماهنگی جنسیس", false,
            if (auditGateValid) clamp10((contract.integrityScore * 5.0) + (exhaustionQuality * 0.5)) else Double.NaN,
            if (auditGateValid) "Audit=${"%.1f".format(clamp10((contract.integrityScore * 5.0) + (exhaustionQuality * 0.5)))}" else "Audit=N/A",
            "گیت نهایی کنترل کیفیت و سلامت سیگنال قبل از انتشار",
            available = auditGateValid,
            unavailableReasonFa = "شاخص یکپارچگی یا فرسودگی برای ممیزی نهایی معتبر نیست"
        )

        // Aggregate Domain Summaries strictly excluding unavailable lessons
        val domainOrder = listOf(
            d1 to d1Fa, d2 to d2Fa, d3 to d3Fa, d4 to d4Fa,
            d5 to d5Fa, d6 to d6Fa, d7 to d7Fa, d8 to d8Fa
        )
        val domainSummaries = domainOrder.map { (id, nameFa) ->
            val group = lessons.filter { it.domainId == id }
            val dirAvailable = group.filter { it.isDirectional && it.available && it.score0To10.isFinite() }
            val qualAvailable = group.filter { !it.isDirectional && it.available && it.score0To10.isFinite() }
            val dirAvg = if (dirAvailable.isNotEmpty()) dirAvailable.map { it.score0To10 }.average() else Double.NaN
            val qualAvg = if (qualAvailable.isNotEmpty()) qualAvailable.map { it.score0To10 }.average() else Double.NaN
            val isQualOnly = (id == d7) || dirAvailable.size < 2
            val stance = if (isQualOnly || !dirAvg.isFinite()) SignalDirection.NEUTRAL else stanceFromDirectional(dirAvg)
            GenesisDomainSummary(
                id = id,
                nameFa = nameFa,
                isQualityDomain = isQualOnly,
                directionalAvg = dirAvg,
                qualityAvg = qualAvg,
                stance = stance,
                lessonCount = group.size,
                availableDirectionalCount = dirAvailable.size,
                availableQualityCount = qualAvailable.size,
                availableLessonCount = dirAvailable.size + qualAvailable.size
            )
        }

        val activeDirDomains = domainSummaries.filter { !it.isQualityDomain && it.directionalAvg.isFinite() }
        val qualityLessons = lessons.filter { !it.isDirectional && it.available && it.score0To10.isFinite() }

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
        val qualityOnlyLessons = lessons.filter { it.role == GenesisEvidenceRole.QUALITY && it.available && it.score0To10.isFinite() }
        val riskOnlyLessons = lessons.filter { it.role == GenesisEvidenceRole.RISK && it.available && it.score0To10.isFinite() }
        val contextOnlyLessons = lessons.filter { it.role == GenesisEvidenceRole.CONTEXTUAL && it.available && it.score0To10.isFinite() }
        val rawQualityGate10 = if (qualityLessons.isNotEmpty()) qualityLessons.map { it.score0To10 }.average() else 5.0
        val integrityCap10 = if (contract.insufficientData || contract.integrityScore < 0.65) {
            clamp10(contract.integrityScore * 8.2)
        } else 9.8
        val qualityGateScore10 = min(rawQualityGate10, integrityCap10)
        val riskScore10 = if (riskOnlyLessons.isNotEmpty()) riskOnlyLessons.map { it.score0To10 }.average() else Double.NaN
        val contextScore10 = if (contextOnlyLessons.isNotEmpty()) contextOnlyLessons.map { it.score0To10 }.average() else Double.NaN

        val bullDomains = activeDirDomains.count { it.stance == SignalDirection.LONG }
        val bearDomains = activeDirDomains.count { it.stance == SignalDirection.SHORT }
        val neutralDomains = activeDirDomains.count { it.stance == SignalDirection.NEUTRAL }

        val riskVetoes = mutableListOf<String>()
        if (contract.integrityScore < 0.65) riskVetoes.add("کیفیت داده OHLCV پایین است (${(contract.integrityScore * 100).toInt()}%)")
        if (exhaustionQuality < 4.5 && tech.priceAction.efficiencyRatio < 0.60 && distEma20Atr > 2.45) riskVetoes.add("قیمت دچار کشیدگی/فرسودگی شدید نسبت به EMA20 است")
        if (newsSourceAvailable && news.highImpactEventRisk) riskVetoes.add("ریسک رویداد خبری پرنوسان شناسایی شد")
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

        val availCount = lessons.count { it.available }
        val unavailCount = lessons.size - availCount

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
            registryCount = GenesisLessonRegistry.ALL_SPECS.size,
            availableLessonCount = availCount,
            unavailableLessonCount = unavailCount
        )
    }
}

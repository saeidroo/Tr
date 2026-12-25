package com.stormsignal.app.domain.engine

import com.stormsignal.app.domain.model.BtcAlignmentSummary
import com.stormsignal.app.domain.model.Candle
import com.stormsignal.app.domain.model.DataContract
import com.stormsignal.app.domain.model.DataQualityStatus
import com.stormsignal.app.domain.model.EntryIntelligencePlan
import com.stormsignal.app.domain.model.EntryMethod
import com.stormsignal.app.domain.model.EntryReadinessStatus
import com.stormsignal.app.domain.model.IndicatorValidityStatus
import com.stormsignal.app.domain.model.MtfDecisionStatus
import com.stormsignal.app.domain.model.MultiTimeframeDecision
import com.stormsignal.app.domain.model.PillarEvaluation
import com.stormsignal.app.domain.model.PumpDumpPhase
import com.stormsignal.app.domain.model.StrictIchimokuSnapshot
import com.stormsignal.app.domain.model.StrictPriceActionSnapshot
import com.stormsignal.app.domain.model.TechnicalBrainReport
import com.stormsignal.app.domain.model.TechnicalBrainResult
import com.stormsignal.app.domain.model.TechnicalDirection
import com.stormsignal.app.domain.model.TimeframeOpinion
import com.stormsignal.app.domain.model.TrendRegime
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * ULTRA-50X Independent Technical Intelligence Engine (Phase 2 — Single-Pass & Zero Legacy IndicatorMath).
 *
 * Produces structured, validity-aware reports with zero fabricated defaults, 5 centralized pillars,
 * 11 trend regimes, 7+7 pump/dump phases, 4H->1D multi-timeframe matrix, entry lifecycle, and real BTC alignment.
 */
object TechnicalIntelligenceEngine {

    const val ANALYSIS_VERSION = "ULTRA-50X-v1"
    private const val FEE_SLIPPAGE_PCT = ExecutionCostPolicy.DEFAULT_ROUND_TRIP_COST_PCT

    fun analyzeReport(
        symbol: String,
        interval: String,
        closedBars: List<Candle>,
        contract: DataContract? = null,
        mtfClosedBars: Map<String, List<Candle>> = emptyMap(),
        btcClosedBars: List<Candle>? = null,
        nowMs: Long = System.currentTimeMillis(),
        precomputedTech: TechnicalBrainResult? = null
    ): TechnicalBrainReport {
        if (closedBars.size < 30) {
            val emptyIchi = StrictPriceActionIchimoku.analyzeIchimokuStrict(closedBars, null)
            val emptyPa = StrictPriceActionIchimoku.analyzePriceActionStrict(
                bars = closedBars,
                pivots = emptyList<StrictIndicatorMath.StrictPivotPoint>(),
                support = 0.0,
                resistance = 0.0,
                ema20 = null,
                atr14 = null,
                rvol = null,
                sourceTimeframe = interval
            )
            return TechnicalBrainReport(
                calculatedAtMs = nowMs,
                symbol = symbol,
                interval = interval,
                direction = TechnicalDirection.INSUFFICIENT_DATA,
                trendStrength0To1 = 0.0,
                trendRegime = TrendRegime.INSUFFICIENT_DATA,
                pumpDumpPhase = PumpDumpPhase.INSUFFICIENT_DATA,
                score0To10 = null,
                confidence0To100 = null,
                dataQuality = DataQualityStatus.INSUFFICIENT_DATA,
                dataCoveragePct = 0.0,
                pillars = emptyList(),
                indicatorValidity = mapOf("CLOSED_BARS" to IndicatorValidityStatus.INSUFFICIENT_BARS),
                strictIchimoku = emptyIchi,
                strictPriceAction = emptyPa,
                mtfDecision = null,
                entryPlan = EntryIntelligencePlan(
                    method = EntryMethod.NONE,
                    status = EntryReadinessStatus.INSUFFICIENT_DATA,
                    direction = TechnicalDirection.INSUFFICIENT_DATA,
                    entryLow = null, entryHigh = null, entryMid = null, stopLoss = null,
                    slBufferAtr = 0.35, tp1 = null, tp2 = null, tp3 = null,
                    rr1Net = null, rr2Net = null, rr3Net = null, feeSlippagePct = FEE_SLIPPAGE_PCT,
                    invalidationFa = "تعداد کندل بسته (${closedBars.size}) کمتر از حداقل ۳۰ کندل است.",
                    expiryTimeMs = null, validityBars = 0, reasonsFa = listOf("کمبود داده معتبر")
                ),
                btcAlignment = BtcAlignmentSummary(
                    "UNKNOWN", null, null, TechnicalDirection.INSUFFICIENT_DATA, 0,
                    "داده نماد یا BTC برای مقایسه کافی نیست."
                ),
                evidenceFa = emptyList(),
                warningsFa = listOf("INSUFFICIENT_DATA: فقط ${closedBars.size} کندل بسته موجود است."),
                weaknessesFa = listOf("سابقه تاریخی ناکافی برای محاسبه شاخص‌های اصلی")
            )
        }

        val closes = closedBars.map { it.close }
        val last = closedBars.last()
        val price = last.close

        // 1. Strict indicator readings (ZERO fabricated fallbacks)
        val ema20R = StrictIndicatorMath.ema(closes, 20)
        val ema50R = StrictIndicatorMath.ema(closes, 50)
        val ema200R = StrictIndicatorMath.ema(closes, 200)
        val rsiR = StrictIndicatorMath.rsi(closes, 14)
        val atrR = StrictIndicatorMath.atr(closedBars, 14)
        val adxR = StrictIndicatorMath.adx(closedBars, 14)
        val macdR = StrictIndicatorMath.macd(closes, 12, 26, 9)
        val ppoR = StrictIndicatorMath.ppo(closes, 12, 26, 9)
        val tsiR = StrictIndicatorMath.tsi(closes, 25, 13)
        val cciR = StrictIndicatorMath.cci(closedBars, 20)
        val uoR = StrictIndicatorMath.ultimateOscillator(closedBars, 7, 14, 28)
        val vwapR = StrictIndicatorMath.rollingVwap(closedBars, 48)
        val cmfR = StrictIndicatorMath.cmf(closedBars, 20)
        val mfiR = StrictIndicatorMath.mfi(closedBars, 14)
        val rvolR = StrictIndicatorMath.relativeVolume(closedBars, 20)
        val erR = StrictIndicatorMath.efficiencyRatio(closes, 14)
        val chopR = StrictIndicatorMath.choppinessIndex(closedBars, 14)

        val pivots = StrictIndicatorMath.confirmedPivots(closedBars, 3, 3)
        val recentSlice = closedBars.takeLast(min(60, closedBars.size))
        val rangeHigh = recentSlice.maxOf { it.high }
        val rangeLow = recentSlice.minOf { it.low }
        val support = pivots.filter { !it.isHigh && it.price <= price * 1.008 }.maxByOrNull { it.price }?.price ?: rangeLow
        val resistance = pivots.filter { it.isHigh && it.price >= price * 0.992 }.minByOrNull { it.price }?.price ?: rangeHigh

        val techResult = precomputedTech ?: TechnicalBrainEngine.analyze(
            closedBars = closedBars,
            includeAnalogs = false,
            sourceTimeframe = interval
        )

        val strictIchi = techResult.strictIchimoku
            ?: StrictPriceActionIchimoku.analyzeIchimokuStrict(closedBars, atrR.value)
        val strictPa = techResult.strictPriceAction
            ?: StrictPriceActionIchimoku.analyzePriceActionStrict(
                bars = closedBars,
                pivots = pivots,
                support = support,
                resistance = resistance,
                ema20 = ema20R.value,
                atr14 = atrR.value,
                rvol = rvolR.value,
                sourceTimeframe = interval
            )

        val validityMap = linkedMapOf(
            "EMA20" to ema20R.status,
            "EMA50" to ema50R.status,
            "EMA200" to ema200R.status,
            "RSI14" to rsiR.status,
            "ATR14" to atrR.status,
            "ADX14" to adxR.status,
            "MACD" to macdR.status,
            "PPO" to ppoR.status,
            "TSI" to tsiR.status,
            "CCI" to cciR.status,
            "UO" to uoR.status,
            "VWAP" to vwapR.status,
            "CMF20" to cmfR.status,
            "MFI14" to mfiR.status,
            "RVOL" to rvolR.status,
            "ER" to erR.status,
            "CHOP" to chopR.status,
            "ICHIMOKU" to strictIchi.status,
            "PRICE_ACTION" to strictPa.status
        )
        val validCount = validityMap.values.count { it == IndicatorValidityStatus.VALID }
        val coveragePct = (validCount.toDouble() / validityMap.size.toDouble()) * 100.0

        val warnings = mutableListOf<String>()
        if (ema200R.status != IndicatorValidityStatus.VALID) {
            warnings.add("EMA200 واقعی نامعتبر است (${closedBars.size} کندل بسته؛ حداقل 200 لازم است).")
        }
        if (!strictIchi.valid) {
            warnings.add("ایچیموکو دقیق (9/26/52 با جابه‌جایی 26) نیاز به حداقل 78 کندل بسته دارد.")
        }
        if (contract?.staleDataWarning == true) warnings.add("داده کندل دریافت‌شده قدیمی/تأخیردار است.")
        if (contract?.volumeOk == false) warnings.add("حجم صفر غیرعادی در کندل‌ها مشاهده شد.")
        if (contract != null && contract.missingBars > 0) warnings.add("${contract.missingBars} کندل گپ در سری شناسایی شد.")

        val dataQuality = when {
            closedBars.size < 35 || coveragePct < 45.0 || (contract?.integrityScore ?: 1.0) < 0.35 -> DataQualityStatus.INSUFFICIENT_DATA
            coveragePct >= 88.0 && (contract?.integrityScore ?: 1.0) >= 0.75 && !warnings.any { it.contains("قدیمی") } -> DataQualityStatus.HIGH
            coveragePct >= 68.0 && (contract?.integrityScore ?: 1.0) >= 0.50 -> DataQualityStatus.MODERATE
            else -> DataQualityStatus.DEGRADED
        }

        // 2. Build 5 strictly weighted, validity-aware pillars
        val pillars = buildFivePillars(
            price = price,
            ema20 = ema20R.value,
            ema50 = ema50R.value,
            ema200 = ema200R.value,
            adx = adxR.value,
            ichimoku = strictIchi,
            pa = strictPa,
            rsi = rsiR.value,
            macd = macdR.value,
            ppo = ppoR.value,
            tsi = tsiR.value,
            cci = cciR.value,
            uo = uoR.value,
            vwap = vwapR.value,
            cmf = cmfR.value,
            mfi = mfiR.value,
            rvol = rvolR.value,
            atr = atrR.value,
            techResult = techResult
        )

        val activePillars = pillars.filter { it.signedSignal != null }
        val activeWeightSum = activePillars.sumOf { it.weight }.coerceAtLeast(0.0)
        val weightedSigned = if (activeWeightSum > 0.0) {
            activePillars.sumOf { (it.signedSignal ?: 0.0) * it.weight } / activeWeightSum
        } else null

        val regime = classifyTrendRegime(
            price = price,
            ema20 = ema20R.value,
            ema50 = ema50R.value,
            ema200 = ema200R.value,
            adx = adxR.value?.adx,
            plusDi = adxR.value?.plusDi,
            minusDi = adxR.value?.minusDi,
            atrPct = atrR.value?.let { (it / price) * 100.0 },
            bbWidthPct = if (techResult.bbWidthPct.isFinite()) techResult.bbWidthPct else 0.0,
            er = erR.value,
            chop = chopR.value,
            dataQuality = dataQuality
        )

        val phase = classifyPumpDumpPhase(
            price = price,
            ema20 = ema20R.value,
            ema50 = ema50R.value,
            atr = atrR.value,
            rsi = rsiR.value,
            rvol = rvolR.value,
            cmf = cmfR.value,
            squeezeOn = techResult.squeezeOn,
            squeezeRelease = techResult.squeezeRelease,
            rangeLow = rangeLow,
            rangeHigh = rangeHigh,
            pa = strictPa,
            closedBars = closedBars
        )
        val overextensionBlocked = phase.isOverextendedRisk

        val direction = when {
            dataQuality == DataQualityStatus.INSUFFICIENT_DATA || weightedSigned == null -> TechnicalDirection.INSUFFICIENT_DATA
            weightedSigned >= 0.18 && activePillars.count { it.direction == TechnicalDirection.LONG } >= 3 -> TechnicalDirection.LONG
            weightedSigned <= -0.18 && activePillars.count { it.direction == TechnicalDirection.SHORT } >= 3 -> TechnicalDirection.SHORT
            else -> TechnicalDirection.NEUTRAL
        }

        val score10 = weightedSigned?.let { (5.0 + it * 4.8).coerceIn(0.2, 9.8) }
        val trendStrength = (adxR.value?.adx?.let { ((it - 10.0) / 35.0).coerceIn(0.0, 1.0) } ?: 0.0) * 0.55 +
            (erR.value?.coerceIn(0.0, 1.0) ?: 0.0) * 0.45

        val dirAgreement = if (activePillars.isNotEmpty() && direction != TechnicalDirection.NEUTRAL && direction != TechnicalDirection.INSUFFICIENT_DATA) {
            activePillars.count { it.direction == direction }.toDouble() / activePillars.size.toDouble()
        } else 0.3
        val confidence = if (weightedSigned == null || dataQuality == DataQualityStatus.INSUFFICIENT_DATA) {
            null
        } else {
            ((abs(weightedSigned) * 0.42 + dirAgreement * 0.34 + (coveragePct / 100.0) * 0.24) * 100.0).coerceIn(10.0, 95.0)
        }

        val evidence = mutableListOf<String>()
        val weaknesses = mutableListOf<String>()
        for (p in pillars) {
            evidence.addAll(p.evidenceFa.take(2))
            weaknesses.addAll(p.weaknessesFa.take(2))
        }
        if (overextensionBlocked) {
            warnings.add("گارد ضدتعقیب فعال: فاز ${phase.labelFa} دارای ریسک اصلاح/برگشت است.")
        }

        val mtfDecision = if (mtfClosedBars.isNotEmpty()) evaluateMultiTimeframe(mtfClosedBars) else null
        val btcAlignment = computeBtcAlignment(symbol, closedBars, btcClosedBars)
        val entryPlan = buildEntryIntelligencePlan(
            interval = interval,
            direction = direction,
            price = price,
            atr = atrR.value,
            support = support,
            resistance = resistance,
            ema20 = ema20R.value,
            pa = strictPa,
            phase = phase,
            dataQuality = dataQuality,
            nowMs = nowMs
        )

        return TechnicalBrainReport(
            calculatedAtMs = nowMs,
            symbol = symbol,
            interval = interval,
            direction = direction,
            trendStrength0To1 = trendStrength.coerceIn(0.0, 1.0),
            trendRegime = regime,
            pumpDumpPhase = phase,
            score0To10 = score10,
            confidence0To100 = confidence,
            dataQuality = dataQuality,
            dataCoveragePct = coveragePct,
            pillars = pillars,
            indicatorValidity = validityMap,
            strictIchimoku = strictIchi,
            strictPriceAction = strictPa,
            mtfDecision = mtfDecision,
            entryPlan = entryPlan,
            btcAlignment = btcAlignment,
            evidenceFa = evidence.distinct(),
            warningsFa = warnings.distinct(),
            weaknessesFa = weaknesses.distinct(),
            overextensionBlocked = overextensionBlocked
        )
    }

    private fun buildFivePillars(
        price: Double,
        ema20: Double?, ema50: Double?, ema200: Double?,
        adx: StrictIndicatorMath.StrictAdxSnapshot?,
        ichimoku: StrictIchimokuSnapshot,
        pa: StrictPriceActionSnapshot,
        rsi: Double?,
        macd: StrictIndicatorMath.StrictMacdSnapshot?,
        ppo: StrictIndicatorMath.StrictPpoSnapshot?,
        tsi: Double?,
        cci: Double?,
        uo: Double?,
        vwap: Double?,
        cmf: Double?,
        mfi: Double?,
        rvol: Double?,
        atr: Double?,
        techResult: TechnicalBrainResult
    ): List<PillarEvaluation> {
        val wMap = StormRegistries.PILLAR_WEIGHTS

        fun eval(id: String, name: String, signals: List<Pair<String, Double?>>, evidence: List<String>, weaknesses: List<String>): PillarEvaluation {
            val valid = signals.mapNotNull { it.second }.filter { it.isFinite() }
            val coverage = if (signals.isNotEmpty()) (valid.size.toDouble() / signals.size.toDouble()) * 100.0 else 0.0
            val w = wMap[name] ?: 0.20
            val avg = if (valid.isNotEmpty()) valid.average().coerceIn(-1.0, 1.0) else null
            val status = if (avg != null) IndicatorValidityStatus.VALID else IndicatorValidityStatus.INSUFFICIENT_BARS
            val dir = when {
                avg == null -> TechnicalDirection.INSUFFICIENT_DATA
                avg >= 0.16 -> TechnicalDirection.LONG
                avg <= -0.16 -> TechnicalDirection.SHORT
                else -> TechnicalDirection.NEUTRAL
            }
            val s10 = avg?.let { (5.0 + it * 4.8).coerceIn(0.2, 9.8) }
            return PillarEvaluation(
                id = id, nameFa = name, weight = w, score0To10 = s10, signedSignal = avg,
                validity = status, direction = dir, coveragePct = coverage,
                weightContribution = (avg ?: 0.0) * w, evidenceFa = evidence, weaknessesFa = weaknesses
            )
        }

        val trendEv = mutableListOf<String>()
        val trendWk = mutableListOf<String>()
        val ema20Sig = ema20?.let { if (price > it) 0.55 else -0.55 }
        val ema50Sig = if (ema20 != null && ema50 != null) (if (ema20 > ema50) 0.7 else -0.7) else null
        val ema200Sig = if (ema50 != null && ema200 != null) (if (ema50 > ema200) 0.75 else -0.75) else null
        val adxSig = adx?.let {
            val diff = (it.plusDi - it.minusDi) / max(it.plusDi + it.minusDi, 1.0)
            (diff * ((it.adx - 10.0) / 25.0).coerceIn(0.3, 1.0)).coerceIn(-1.0, 1.0)
        }
        if (ema200 == null) trendWk.add("EMA200 واقعی به علت کمبود کندل حذف شد.")
        else trendEv.add(if (price > ema200) "قیمت بالای EMA200 واقعی" else "قیمت زیر EMA200 واقعی")
        if (ichimoku.valid) trendEv.add(ichimoku.summaryFa) else trendWk.add("ایچیموکو دقیق نامعتبر (<78 کندل).")
        val pTrend = eval("trend", "روند", listOf("EMA20" to ema20Sig, "EMA50" to ema50Sig, "EMA200" to ema200Sig, "ADX" to adxSig, "ICHIMOKU" to ichimoku.signedSignal), trendEv, trendWk)

        val structEv = mutableListOf<String>()
        val structWk = mutableListOf<String>()
        val hhSig = when (pa.hhHlState) { "HH_HL" -> 0.6; "LH_LL" -> -0.6; "RANGE" -> 0.0; else -> null }
        val bosSig = when (pa.bosState) { "BULLISH_BOS" -> 0.85; "BEARISH_BOS" -> -0.85; else -> if (pa.valid) 0.0 else null }
        val mssSig = when (pa.mssState) { "BULLISH_MSS" -> 0.9; "BEARISH_MSS" -> -0.9; else -> null }
        val flipSig = when (pa.srFlipZone) { "BULLISH_FLIP" -> 0.7; "BEARISH_FLIP" -> -0.7; else -> null }
        val fakeSig = when (pa.failedBreakout) { "FAILED_BULL_BREAKOUT" -> -0.7; "FAILED_BEAR_BREAKDOWN" -> 0.7; else -> null }
        if (pa.valid) structEv.add(pa.summaryFa) else structWk.add("ساختار پرایس‌اکشن نامعتبر.")
        if (pa.failedBreakout != "NONE") structWk.add("هشدار شکست کاذب: ${pa.failedBreakout}")
        val pStruct = eval("structure", "ساختار", listOf("HH_HL" to hhSig, "BOS" to bosSig, "MSS" to mssSig, "FLIP" to flipSig, "FAKEOUT" to fakeSig, "PAT" to pa.patternStrength), structEv, structWk)

        val obSig = techResult.engineById("smc_order_blocks")?.signedSignal
        val fvgSig = techResult.engineById("smc_fvg_imbalance")?.signedSignal
        val sweepSig = when (pa.liquiditySweep) { "BULLISH_SWEEP" -> 0.8; "BEARISH_SWEEP" -> -0.8; else -> techResult.engineById("smc_liquidity_sweeps")?.signedSignal }
        val smcEv = mutableListOf<String>()
        pa.eqhLevel?.let { smcEv.add("استخر نقدینگی EQH در ${TechnicalBrainEngine.formatSmartPrice(it)}") }
        pa.eqlLevel?.let { smcEv.add("استخر نقدینگی EQL در ${TechnicalBrainEngine.formatSmartPrice(it)}") }
        if (pa.liquiditySweep != "NONE") smcEv.add("جاروی نقدینگی فعال: ${pa.liquiditySweep}")
        val pSmc = eval("smc", "SMC", listOf("OB" to obSig, "FVG" to fvgSig, "SWEEP" to sweepSig), smcEv, emptyList())

        val safeAtr = atr?.takeIf { it > 0.0 }
        val rsiSig = rsi?.let { ((it - 50.0) / 30.0).coerceIn(-1.0, 1.0) }
        val macdSig = if (macd != null && safeAtr != null) tanh(macd.histogram / (safeAtr * 0.42)) else null
        val ppoSig = ppo?.let { tanh(it.ppoLine / 2.2) }
        val tsiSig = tsi?.let { (it / 40.0).coerceIn(-1.0, 1.0) }
        val cciSig = cci?.let { (it / 160.0).coerceIn(-1.0, 1.0) }
        val uoSig = uo?.let { ((it - 50.0) / 26.0).coerceIn(-1.0, 1.0) }
        val momEv = mutableListOf<String>(); val momWk = mutableListOf<String>()
        rsi?.let { momEv.add("RSI14=${"%.1f".format(it)}") } ?: momWk.add("RSI14 نامعتبر")
        ppo?.let { momEv.add("PPO=${"%+.2f".format(it.ppoLine)}%") } ?: momWk.add("PPO نامعتبر")
        tsi?.let { momEv.add("TSI=${"%.1f".format(it)}") } ?: momWk.add("TSI نامعتبر")
        val pMom = eval("momentum", "مومنتوم", listOf("RSI" to rsiSig, "MACD" to macdSig, "PPO" to ppoSig, "TSI" to tsiSig, "CCI" to cciSig, "UO" to uoSig), momEv, momWk)

        val cmfSig = cmf?.let { (it * 3.0).coerceIn(-1.0, 1.0) }
        val mfiSig = mfi?.let { ((it - 50.0) / 34.0).coerceIn(-1.0, 1.0) }
        val vwapSig = if (vwap != null && safeAtr != null) ((price - vwap) / (safeAtr * 2.2)).coerceIn(-1.0, 1.0) else null
        val dirSign = when (techResult.direction) {
            com.stormsignal.app.domain.model.SignalDirection.LONG -> 1.0
            com.stormsignal.app.domain.model.SignalDirection.SHORT -> -1.0
            else -> if (techResult.lastBarClosePos > 0.6) 1.0 else if (techResult.lastBarClosePos < 0.4) -1.0 else 0.0
        }
        val rvolDir = if (rvol != null && rvol >= 1.25 && dirSign != 0.0) dirSign * ((rvol - 1.0) * 0.45).coerceIn(0.15, 0.85) else null
        val volEv = mutableListOf<String>(); val volWk = mutableListOf<String>()
        cmf?.let { volEv.add("CMF20=${"%+.2f".format(it)}") } ?: volWk.add("CMF20 نامعتبر")
        mfi?.let { volEv.add("MFI14=${"%.1f".format(it)}") } ?: volWk.add("MFI14 نامعتبر")
        rvol?.let { volEv.add("RVOL=${"%.2f".format(it)}x") } ?: volWk.add("RVOL نامعتبر")
        val pVol = eval("volume", "حجم", listOf("CMF" to cmfSig, "MFI" to mfiSig, "VWAP" to vwapSig, "RVOL" to rvolDir), volEv, volWk)

        return listOf(pTrend, pStruct, pSmc, pMom, pVol)
    }

    fun classifyTrendRegime(
        price: Double, ema20: Double?, ema50: Double?, ema200: Double?,
        adx: Double?, plusDi: Double?, minusDi: Double?, atrPct: Double?,
        bbWidthPct: Double, er: Double?, chop: Double?, dataQuality: DataQualityStatus
    ): TrendRegime {
        if (dataQuality == DataQualityStatus.INSUFFICIENT_DATA || ema20 == null || adx == null) return TrendRegime.INSUFFICIENT_DATA
        if (atrPct != null && atrPct >= 6.5) return TrendRegime.HIGH_VOLATILITY
        if (bbWidthPct in 0.01..2.5 && adx < 18.0) return TrendRegime.LOW_VOLATILITY
        if ((chop != null && chop > 61.8) || (er != null && er < 0.22 && adx < 20.0)) return TrendRegime.SIDEWAYS
        val bullStack = ema50 != null && ema20 > ema50 && (ema200 == null || ema50 > ema200) && price > ema20
        val bearStack = ema50 != null && ema20 < ema50 && (ema200 == null || ema50 < ema200) && price < ema20
        val diBull = (plusDi ?: 0.0) > (minusDi ?: 0.0)
        val diBear = (minusDi ?: 0.0) > (plusDi ?: 0.0)
        return when {
            bullStack && adx >= 28.0 && diBull -> TrendRegime.STRONG_BULLISH
            bullStack && adx >= 20.0 -> TrendRegime.BULLISH
            price > ema20 && (ema50 == null || ema20 >= ema50) && diBull -> TrendRegime.WEAK_BULLISH
            bearStack && adx >= 28.0 && diBear -> TrendRegime.STRONG_BEARISH
            bearStack && adx >= 20.0 -> TrendRegime.BEARISH
            price < ema20 && (ema50 == null || ema20 <= ema50) && diBear -> TrendRegime.WEAK_BEARISH
            ema50 != null && ((price > ema20 && ema20 < ema50) || (price < ema20 && ema20 > ema50)) -> TrendRegime.TREND_TRANSITION
            else -> TrendRegime.SIDEWAYS
        }
    }

    fun classifyPumpDumpPhase(
        price: Double, ema20: Double?, ema50: Double?, atr: Double?, rsi: Double?,
        rvol: Double?, cmf: Double?, squeezeOn: Boolean, squeezeRelease: Boolean,
        rangeLow: Double, rangeHigh: Double, pa: StrictPriceActionSnapshot, closedBars: List<Candle>
    ): PumpDumpPhase {
        if (closedBars.size < 30 || atr == null || atr <= 0.0 || rsi == null) return PumpDumpPhase.INSUFFICIENT_DATA
        val pos = if (rangeHigh > rangeLow) (price - rangeLow) / (rangeHigh - rangeLow) else 0.5
        val ema20DistAtr = ema20?.let { (price - it) / atr } ?: 0.0
        val ret3Atr = if (closedBars.size >= 4) (price - closedBars[closedBars.size - 4].close) / atr else 0.0
        val volExp = rvol != null && rvol >= 1.35
        if ((rsi >= 79.0 || ema20DistAtr >= 2.8) && (cmf != null && cmf < 0.05 || pa.failedBreakout == "FAILED_BULL_BREAKOUT")) return PumpDumpPhase.REVERSAL_RISK
        if (rsi >= 76.0 || ema20DistAtr >= 2.6 || ret3Atr >= 3.2) return PumpDumpPhase.OVEREXTENDED
        if (rsi <= 24.0 || ema20DistAtr <= -2.6 || ret3Atr <= -3.2) return PumpDumpPhase.OVERSOLD
        if (pos > 0.72 && (cmf != null && cmf < -0.04) && pa.failedBreakout == "FAILED_BULL_BREAKOUT") return PumpDumpPhase.DISTRIBUTION
        if (pos < 0.28 && (cmf != null && cmf > 0.04) && pa.failedBreakout == "FAILED_BEAR_BREAKDOWN") return PumpDumpPhase.ACCUMULATION_RISK
        if (pa.breakoutState == "BULLISH_BREAKOUT" && volExp) return PumpDumpPhase.BREAKOUT
        if (ema20 != null && price > ema20 && (ema50 == null || ema20 > ema50) && ret3Atr >= 1.1 && rvol != null && rvol >= 1.15) return PumpDumpPhase.ACTIVE_PUMP
        if (pos <= 0.58 && (squeezeOn || squeezeRelease) && cmf != null && cmf >= 0.02 && rvol != null && rvol >= 1.10 && ret3Atr in -0.4..1.4) return PumpDumpPhase.PRE_PUMP
        if (pos <= 0.42 && squeezeOn && cmf != null && cmf >= 0.0) return PumpDumpPhase.ACCUMULATION
        if (pa.breakoutState == "BEARISH_BREAKDOWN" && volExp) return PumpDumpPhase.BREAKDOWN
        if (ema20 != null && price < ema20 && (ema50 == null || ema20 < ema50) && ret3Atr <= -1.1 && rvol != null && rvol >= 1.15) return PumpDumpPhase.ACTIVE_DUMP
        if (pos >= 0.42 && (squeezeOn || squeezeRelease) && cmf != null && cmf <= -0.02 && rvol != null && rvol >= 1.10 && ret3Atr in -1.4..0.4) return PumpDumpPhase.PRE_DUMP
        if (pos >= 0.62 && squeezeOn && cmf != null && cmf <= 0.0) return PumpDumpPhase.DISTRIBUTION
        return PumpDumpPhase.NEUTRAL
    }

    fun evaluateMultiTimeframe(mtfClosedBars: Map<String, List<Candle>>): MultiTimeframeDecision {
        val opinions = LinkedHashMap<String, TimeframeOpinion>()
        for (tf in StormRegistries.ORDERED_TIMEFRAME_CODES) {
            val spec = StormRegistries.specFor(tf)
            val bars = mtfClosedBars[tf].orEmpty()
            if (bars.size < spec.minAnalysisBars) {
                opinions[tf] = TimeframeOpinion(
                    tf, spec.role, false, bars.size, TechnicalDirection.INSUFFICIENT_DATA,
                    TrendRegime.INSUFFICIENT_DATA, PumpDumpPhase.INSUFFICIENT_DATA, null, 0.0,
                    DataQualityStatus.INSUFFICIENT_DATA, 0.0, null, null, null, null, null, null,
                    "داده ناکافی", "کندل بسته کافی نیست (${bars.size}/${spec.minAnalysisBars})",
                    emptyList(), listOf("تایم‌فریم $tf فاقد حداقل کندل معتبر است.")
                )
                continue
            }
            val closes = bars.map { it.close }
            val rep = analyzeReport("", tf, bars)
            opinions[tf] = TimeframeOpinion(
                tf, spec.role, true, bars.size, rep.direction, rep.trendRegime, rep.pumpDumpPhase,
                rep.score0To10, rep.trendStrength0To1, rep.dataQuality, rep.dataCoveragePct,
                StrictIndicatorMath.ema(closes, 20).value, StrictIndicatorMath.ema(closes, 50).value,
                StrictIndicatorMath.ema(closes, 200).value, StrictIndicatorMath.rsi(closes, 14).value,
                StrictIndicatorMath.adx(bars, 14).value?.adx, StrictIndicatorMath.relativeVolume(bars, 20).value,
                rep.strictPriceAction.structureStateFa, "فاز ${tf}: ${rep.pumpDumpPhase.labelFa}",
                rep.evidenceFa.take(3), rep.warningsFa.take(2)
            )
        }
        val h4 = opinions["4h"]; val d1 = opinions["1d"]; val h1 = opinions["1h"]; val m15 = opinions["15m"]; val w1 = opinions["1w"]
        val confirmReasons = mutableListOf<String>(); val rejectReasons = mutableListOf<String>(); val conflicts = mutableListOf<String>()
        val discDir = h4?.direction ?: TechnicalDirection.INSUFFICIENT_DATA
        val discPhase = h4?.pumpDumpPhase ?: PumpDumpPhase.INSUFFICIENT_DATA
        val status = when {
            h4 == null || !h4.available || discDir == TechnicalDirection.INSUFFICIENT_DATA -> { rejectReasons.add("تایم‌فریم 4H داده کافی ندارد."); MtfDecisionStatus.INSUFFICIENT_DATA }
            d1 == null || !d1.available || d1.direction == TechnicalDirection.INSUFFICIENT_DATA -> { conflicts.add("تایم‌فریم 1D در دسترس نیست."); MtfDecisionStatus.EARLY_WATCH }
            discDir == TechnicalDirection.LONG && d1.direction == TechnicalDirection.SHORT -> { rejectReasons.add("تضاد 4H با 1D."); conflicts.add("4H (LONG) ↔ 1D (SHORT)"); MtfDecisionStatus.REJECTED }
            discDir == TechnicalDirection.SHORT && d1.direction == TechnicalDirection.LONG -> { rejectReasons.add("تضاد 4H با 1D."); conflicts.add("4H (SHORT) ↔ 1D (LONG)"); MtfDecisionStatus.REJECTED }
            discDir != TechnicalDirection.NEUTRAL && d1.direction == discDir -> {
                confirmReasons.add("هم‌راستایی 4H و 1D.")
                if (h4.pumpDumpPhase.isOverextendedRisk) { conflicts.add("کشیدگی 4H."); MtfDecisionStatus.WAIT_CONFLICT } else MtfDecisionStatus.CONFIRMED
            }
            discPhase in setOf(PumpDumpPhase.PRE_PUMP, PumpDumpPhase.PRE_DUMP, PumpDumpPhase.ACCUMULATION, PumpDumpPhase.DISTRIBUTION) -> MtfDecisionStatus.EARLY_WATCH
            else -> MtfDecisionStatus.WAIT_CONFLICT
        }
        val entryReady = status == MtfDecisionStatus.CONFIRMED && (h1?.direction == discDir || m15?.direction == discDir)
        val macroFa = if (w1 != null && w1.available) "بستر کلان 1W: ${w1.trendRegime.labelFa}" else "بستر کلان 1W: داده ناکافی"
        return MultiTimeframeDecision(status, "4h", "1d", "1w", discDir, discPhase, opinions, confirmReasons, rejectReasons, conflicts, entryReady, macroFa)
    }

    fun computeBtcAlignment(symbol: String, symbolBars: List<Candle>, btcBars: List<Candle>?): BtcAlignmentSummary {
        if (symbol.uppercase().startsWith("BTC")) return BtcAlignmentSummary("NEUTRAL", 1.0, 0.0, TechnicalDirection.NEUTRAL, symbolBars.size, "نماد مرجع بیت‌کوین است.")
        if (btcBars.isNullOrEmpty() || symbolBars.size < 20) return BtcAlignmentSummary("UNKNOWN", null, null, TechnicalDirection.INSUFFICIENT_DATA, 0, "داده هم‌تراز BTC موجود نیست.")
        val aligned = UtcTimeAlignment.alignSeriesByTimestamp(symbolBars, btcBars)
        if (aligned.size < 16) return BtcAlignmentSummary("UNKNOWN", null, null, TechnicalDirection.INSUFFICIENT_DATA, aligned.size, "هم‌پوشانی زمانی کافی با BTC وجود ندارد.")
        val symRets = ArrayList<Double>(aligned.size - 1)
        val btcRets = ArrayList<Double>(aligned.size - 1)
        for (i in 1 until aligned.size) {
            val sPrev = aligned[i - 1].first.close; val bPrev = aligned[i - 1].second.close
            if (sPrev > 0.0 && bPrev > 0.0) {
                symRets.add((aligned[i].first.close - sPrev) / sPrev)
                btcRets.add((aligned[i].second.close - bPrev) / bPrev)
            }
        }
        if (symRets.size < 15) return BtcAlignmentSummary("UNKNOWN", null, null, TechnicalDirection.INSUFFICIENT_DATA, symRets.size, "بازده هم‌تراز کافی نیست.")
        val meanS = symRets.average(); val meanB = btcRets.average()
        var cov = 0.0; var varS = 0.0; var varB = 0.0
        for (i in symRets.indices) {
            val ds = symRets[i] - meanS; val db = btcRets[i] - meanB
            cov += ds * db; varS += ds * ds; varB += db * db
        }
        val denom = sqrt(varS * varB)
        val corr = if (denom > 1e-12) (cov / denom).coerceIn(-1.0, 1.0) else null
        val lookback = min(aligned.size - 1, 14)
        val symPerf = ((aligned.last().first.close - aligned[aligned.size - 1 - lookback].first.close) / aligned[aligned.size - 1 - lookback].first.close) * 100.0
        val btcPerf = ((aligned.last().second.close - aligned[aligned.size - 1 - lookback].second.close) / aligned[aligned.size - 1 - lookback].second.close) * 100.0
        val rsPct = symPerf - btcPerf
        val btcDir = when { btcPerf > 1.2 -> TechnicalDirection.LONG; btcPerf < -1.2 -> TechnicalDirection.SHORT; else -> TechnicalDirection.NEUTRAL }
        val status = when {
            corr == null -> "UNKNOWN"
            btcDir == TechnicalDirection.NEUTRAL -> "NEUTRAL"
            (symPerf > 0.0 && btcPerf > 0.0) || (symPerf < 0.0 && btcPerf < 0.0) -> "ALIGNED"
            else -> "CONFLICT"
        }
        return BtcAlignmentSummary(status, corr, rsPct, btcDir, aligned.size, "همبستگی: ${corr?.let { "%.2f".format(it) } ?: "UNKNOWN"} | RS: ${"%+.2f".format(rsPct)}%")
    }

    fun buildEntryIntelligencePlan(
        interval: String, direction: TechnicalDirection, price: Double, atr: Double?,
        support: Double, resistance: Double, ema20: Double?, pa: StrictPriceActionSnapshot,
        phase: PumpDumpPhase, dataQuality: DataQualityStatus, nowMs: Long
    ): EntryIntelligencePlan {
        val spec = StormRegistries.specFor(interval)
        val expiryMs = nowMs + (spec.seconds * spec.expiryBars * 1000L)
        if (dataQuality == DataQualityStatus.INSUFFICIENT_DATA || atr == null || atr <= 0.0 || direction == TechnicalDirection.INSUFFICIENT_DATA) {
            return EntryIntelligencePlan(EntryMethod.NONE, EntryReadinessStatus.INSUFFICIENT_DATA, direction, null, null, null, null, 0.35, null, null, null, null, null, null, FEE_SLIPPAGE_PCT, "داده معتبر برای برنامه ورود موجود نیست.", null, 0, listOf("INSUFFICIENT_DATA"))
        }
        if (direction == TechnicalDirection.NEUTRAL) {
            return EntryIntelligencePlan(EntryMethod.NONE, EntryReadinessStatus.WAITING, direction, null, null, null, null, 0.35, null, null, null, null, null, null, FEE_SLIPPAGE_PCT, "جهت تکنیکال خنثی است.", expiryMs, spec.expiryBars, listOf("خنثی"))
        }
        val isLong = direction == TechnicalDirection.LONG
        val method = when {
            (isLong && pa.retestState == "BULLISH_RETEST") || (!isLong && pa.retestState == "BEARISH_RETEST") -> EntryMethod.RETEST
            (isLong && pa.breakoutState == "BULLISH_BREAKOUT") || (!isLong && pa.breakoutState == "BEARISH_BREAKDOWN") -> EntryMethod.BREAKOUT
            else -> EntryMethod.PULLBACK
        }
        val anchor = when (method) {
            EntryMethod.PULLBACK -> ema20?.takeIf { if (isLong) it < price else it > price } ?: price
            else -> price
        }
        val entryLow = (anchor - atr * 0.25).coerceAtLeast(1e-9)
        val entryHigh = (anchor + atr * 0.25).coerceAtLeast(entryLow)
        val entryMid = (entryLow + entryHigh) * 0.5
        val slBufferAtr = 0.35
        val stopLoss = if (isLong) {
            val sf = support - atr * slBufferAtr
            val af = entryMid - atr * 1.65
            min(if (sf < entryMid && (entryMid - sf) in (atr * 0.8)..(atr * 2.8)) sf else af, entryMid - atr * 1.05)
        } else {
            val sc = resistance + atr * slBufferAtr
            val ac = entryMid + atr * 1.65
            max(if (sc > entryMid && (sc - entryMid) in (atr * 0.8)..(atr * 2.8)) sc else ac, entryMid + atr * 1.05)
        }
        val risk = abs(entryMid - stopLoss).coerceAtLeast(entryMid * 0.004)
        val tp1 = if (isLong) entryMid + risk * 1.6 else entryMid - risk * 1.6
        val tp2 = if (isLong) entryMid + risk * 2.5 else entryMid - risk * 2.5
        val tp3 = if (isLong) entryMid + risk * 3.8 else entryMid - risk * 3.8
        val riskPct = (risk / entryMid) * 100.0
        val netFactor = ((riskPct - FEE_SLIPPAGE_PCT) / riskPct.coerceAtLeast(0.01)).coerceAtLeast(0.0)
        val status = when {
            phase.isOverextendedRisk -> EntryReadinessStatus.WAITING
            (isLong && price <= stopLoss) || (!isLong && price >= stopLoss) -> EntryReadinessStatus.INVALIDATED
            method in setOf(EntryMethod.BREAKOUT, EntryMethod.RETEST) && (abs(tp1 - entryMid) / risk) * netFactor >= 1.25 -> EntryReadinessStatus.READY
            else -> EntryReadinessStatus.WAITING
        }
        return EntryIntelligencePlan(
            method, status, direction, entryLow, entryHigh, entryMid, stopLoss, slBufferAtr,
            tp1, tp2, tp3,
            (abs(tp1 - entryMid) / risk) * netFactor,
            (abs(tp2 - entryMid) / risk) * netFactor,
            (abs(tp3 - entryMid) / risk) * netFactor,
            FEE_SLIPPAGE_PCT,
            if (isLong) "ابطال با بسته شدن کندل زیر ${TechnicalBrainEngine.formatSmartPrice(stopLoss)}" else "ابطال با بسته شدن کندل بالای ${TechnicalBrainEngine.formatSmartPrice(stopLoss)}",
            expiryMs, spec.expiryBars, listOf("روش: ${method.labelFa}")
        )
    }
}

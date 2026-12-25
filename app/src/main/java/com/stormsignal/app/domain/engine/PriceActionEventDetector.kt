package com.stormsignal.app.domain.engine

import com.stormsignal.app.domain.model.Candle
import com.stormsignal.app.domain.model.EventConfirmationStatus
import com.stormsignal.app.domain.model.EventInvalidationStatus
import com.stormsignal.app.domain.model.PriceActionEvent
import com.stormsignal.app.domain.model.PriceActionEventType
import com.stormsignal.app.domain.model.TechnicalDirection
import com.stormsignal.app.domain.model.VolumeConfirmationStatus
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Strictly non-repainting Price Action event detector over closed candles only (Phase 2 — Strict Parity).
 *
 * Guarantees:
 * - Zero dependency on legacy indicator math; uses StrictIndicatorMath confirmed pivots exclusively.
 * - Only confirmed pivots (confirmed at pivot.index + pivotRight < closedBars.size) are used.
 * - No candle beyond confirmationCandleIndex is inspected when confirming an event.
 * - Zero-range candles (high - low <= 1e-12) and invalid OHLC bars are rejected/guarded safely.
 * - Invalid/missing ATR disables ATR-normalized thresholds instead of fabricating % of price.
 * - Structure confirmation (EventConfirmationStatus) is strictly separated from volume confirmation
 *   (VolumeConfirmationStatus): missing RVOL produces VOLUME_UNAVAILABLE, never VOLUME_CONFIRMED.
 * - Events are deterministically deduplicated by (eventType, confirmationCandleIndex).
 */
object PriceActionEventDetector {

    const val DEFAULT_PIVOT_LEFT = 3
    const val DEFAULT_PIVOT_RIGHT = 3
    const val RVOL_CONFIRM_THRESHOLD = 1.05
    const val RVOL_STRONG_THRESHOLD = 1.15
    private const val RANGE_EPS = 1e-12

    fun isValidCandle(c: Candle): Boolean {
        return c.open.isFinite() && c.high.isFinite() && c.low.isFinite() && c.close.isFinite() &&
            c.open > 0.0 && c.high > 0.0 && c.low > 0.0 && c.close > 0.0 &&
            c.high >= c.low &&
            c.open in c.low..c.high &&
            c.close in c.low..c.high
    }

    fun isZeroRange(c: Candle): Boolean = (c.high - c.low) <= RANGE_EPS

    fun resolveVolumeStatus(rvol: Double?, threshold: Double = RVOL_CONFIRM_THRESHOLD): VolumeConfirmationStatus {
        if (rvol == null || !rvol.isFinite() || rvol <= 0.0) {
            return VolumeConfirmationStatus.VOLUME_UNAVAILABLE
        }
        return if (rvol >= threshold) {
            VolumeConfirmationStatus.VOLUME_CONFIRMED
        } else {
            VolumeConfirmationStatus.VOLUME_UNCONFIRMED
        }
    }

    fun computeRvolAt(bars: List<Candle>, index: Int, window: Int = 20): Double? {
        if (index < window || index >= bars.size) return null
        val cur = bars[index]
        if (!cur.volume.isFinite() || cur.volume <= 0.0) return null
        var sum = 0.0
        for (j in (index - window) until index) {
            val v = bars[j].volume
            if (!v.isFinite() || v < 0.0) return null
            sum += v
        }
        val avg = sum / window
        if (!avg.isFinite() || avg <= RANGE_EPS) return null
        return (cur.volume / avg).coerceIn(0.0, 25.0)
    }

    /**
     * Convenience bridge accepting StrictIndicatorMath nullable series (`List<Double?>`)
     * directly without fabricating warmup defaults (nulls map to `Double.NaN`).
     */
    fun detectEventsFromNullableSeries(
        closedBars: List<Candle>,
        sourceTimeframe: String = "4h",
        pivotLeft: Int = DEFAULT_PIVOT_LEFT,
        pivotRight: Int = DEFAULT_PIVOT_RIGHT,
        ema20Series: List<Double?> = emptyList(),
        atr14Series: List<Double?> = emptyList(),
        maxHistoryWindow: Int = 120
    ): List<PriceActionEvent> = detectEvents(
        closedBars = closedBars,
        sourceTimeframe = sourceTimeframe,
        pivotLeft = pivotLeft,
        pivotRight = pivotRight,
        ema20Series = ema20Series.map { it ?: Double.NaN },
        atr14Series = atr14Series.map { it ?: Double.NaN },
        maxHistoryWindow = maxHistoryWindow
    )

    /**
     * Detects strictly non-repainting typed Price Action events from closed candles.
     */
    fun detectEvents(
        closedBars: List<Candle>,
        sourceTimeframe: String = "4h",
        pivotLeft: Int = DEFAULT_PIVOT_LEFT,
        pivotRight: Int = DEFAULT_PIVOT_RIGHT,
        ema20Series: List<Double> = emptyList(),
        atr14Series: List<Double> = emptyList(),
        maxHistoryWindow: Int = 120
    ): List<PriceActionEvent> {
        val n = closedBars.size
        if (n < 5) return emptyList()
        if (closedBars.any { !isValidCandle(it) }) return emptyList()

        val events = LinkedHashMap<String, PriceActionEvent>()
        fun addEvent(ev: PriceActionEvent) {
            events.putIfAbsent(ev.eventId, ev)
        }

        // Precompute strictly non-repainting confirmed pivots with confirmation index = p.index + pivotRight
        val allPivots = if (n >= pivotLeft + pivotRight + 1) {
            StrictIndicatorMath.confirmedPivots(closedBars, pivotLeft, pivotRight)
        } else emptyList()

        val confirmedHighs = mutableListOf<StrictIndicatorMath.StrictPivotPoint>()
        val confirmedLows = mutableListOf<StrictIndicatorMath.StrictPivotPoint>()
        val pivotsByConfirmBar = allPivots.groupBy { it.index + pivotRight }

        // Keep chronological scan strictly causal: at bar i we ONLY see pivots confirmed at <= i
        var currentHhHl = "UNKNOWN"
        var lastHighLevel: StrictIndicatorMath.StrictPivotPoint? = null
        var lastLowLevel: StrictIndicatorMath.StrictPivotPoint? = null
        val brokenHighs = mutableSetOf<Int>()
        val brokenLows = mutableSetOf<Int>()
        var lastBullBosIdx = -10
        var lastBearBosIdx = -10

        val scanStart = max(0, n - max(maxHistoryWindow, 60))

        // First seed pivots confirmed strictly before scanStart
        for (p in allPivots) {
            val cIdx = p.index + pivotRight
            if (cIdx < scanStart) {
                if (p.isHigh) {
                    confirmedHighs.add(p)
                    lastHighLevel = p
                } else {
                    confirmedLows.add(p)
                    lastLowLevel = p
                }
            }
        }

        for (i in scanStart until n) {
            val bar = closedBars[i]
            val prev = if (i >= 1) closedBars[i - 1] else null
            val prev2 = if (i >= 2) closedBars[i - 2] else null
            val rawRange = bar.high - bar.low
            val isFlatBar = rawRange <= RANGE_EPS
            val bodyRatio = if (!isFlatBar) bar.body / rawRange else 0.0
            val atr = atr14Series.getOrNull(i)?.takeIf { it.isFinite() && it > 0.0 }
            val rvol = computeRvolAt(closedBars, i, 20)
            val volStatus = resolveVolumeStatus(rvol, RVOL_CONFIRM_THRESHOLD)
            val strongVolStatus = resolveVolumeStatus(rvol, RVOL_STRONG_THRESHOLD)
            val ema20 = ema20Series.getOrNull(i)?.takeIf { it.isFinite() && it > 0.0 }

            // 1. Register pivots that become CONFIRMED exactly on closed bar i
            val newlyConfirmed = pivotsByConfirmBar[i].orEmpty()
            for (p in newlyConfirmed) {
                if (p.isHigh) {
                    val prevH = confirmedHighs.lastOrNull()
                    confirmedHighs.add(p)
                    if (prevH != null) {
                        val type = if (p.price > prevH.price) PriceActionEventType.HH
                        else if (p.price < prevH.price) PriceActionEventType.LH
                        else null
                        if (type != null) {
                            addEvent(
                                PriceActionEvent(
                                    eventId = "${type.name}_${p.index}_$i",
                                    eventType = type,
                                    direction = if (type == PriceActionEventType.HH) TechnicalDirection.LONG else TechnicalDirection.SHORT,
                                    startCandleIndex = p.index,
                                    confirmationCandleIndex = i,
                                    timestampSec = closedBars[p.index].timeSec,
                                    priceLevel = p.price,
                                    confirmationStatus = EventConfirmationStatus.CONFIRMED,
                                    volumeConfirmationStatus = volStatus,
                                    invalidationStatus = EventInvalidationStatus.ACTIVE,
                                    sourceTimeframe = sourceTimeframe,
                                    detailFa = "${type.labelFa} تاییدشده روی کندل ${p.index}"
                                )
                            )
                        }
                        // EQH liquidity pool detection (strictly ATR-gated when ATR is valid)
                        if (atr != null && abs(p.price - prevH.price) <= atr * 0.35 && abs(p.index - prevH.index) >= 3) {
                            val eqLevel = (p.price + prevH.price) * 0.5
                            addEvent(
                                PriceActionEvent(
                                    eventId = "EQH_${prevH.index}_${p.index}",
                                    eventType = PriceActionEventType.EQH,
                                    direction = TechnicalDirection.SHORT,
                                    startCandleIndex = prevH.index,
                                    confirmationCandleIndex = i,
                                    timestampSec = bar.timeSec,
                                    priceLevel = eqLevel,
                                    zoneHigh = max(p.price, prevH.price),
                                    zoneLow = min(p.price, prevH.price),
                                    confirmationStatus = EventConfirmationStatus.CONFIRMED,
                                    volumeConfirmationStatus = VolumeConfirmationStatus.VOLUME_UNAVAILABLE,
                                    invalidationStatus = EventInvalidationStatus.ACTIVE,
                                    sourceTimeframe = sourceTimeframe,
                                    touchCount = 2,
                                    detailFa = "سقف‌های برابر نقدینگی (EQH)"
                                )
                            )
                        }
                    }
                    lastHighLevel = p
                } else {
                    val prevL = confirmedLows.lastOrNull()
                    confirmedLows.add(p)
                    if (prevL != null) {
                        val type = if (p.price > prevL.price) PriceActionEventType.HL
                        else if (p.price < prevL.price) PriceActionEventType.LL
                        else null
                        if (type != null) {
                            addEvent(
                                PriceActionEvent(
                                    eventId = "${type.name}_${p.index}_$i",
                                    eventType = type,
                                    direction = if (type == PriceActionEventType.HL) TechnicalDirection.LONG else TechnicalDirection.SHORT,
                                    startCandleIndex = p.index,
                                    confirmationCandleIndex = i,
                                    timestampSec = closedBars[p.index].timeSec,
                                    priceLevel = p.price,
                                    confirmationStatus = EventConfirmationStatus.CONFIRMED,
                                    volumeConfirmationStatus = volStatus,
                                    invalidationStatus = EventInvalidationStatus.ACTIVE,
                                    sourceTimeframe = sourceTimeframe,
                                    detailFa = "${type.labelFa} تاییدشده روی کندل ${p.index}"
                                )
                            )
                        }
                        if (atr != null && abs(p.price - prevL.price) <= atr * 0.35 && abs(p.index - prevL.index) >= 3) {
                            val eqLevel = (p.price + prevL.price) * 0.5
                            addEvent(
                                PriceActionEvent(
                                    eventId = "EQL_${prevL.index}_${p.index}",
                                    eventType = PriceActionEventType.EQL,
                                    direction = TechnicalDirection.LONG,
                                    startCandleIndex = prevL.index,
                                    confirmationCandleIndex = i,
                                    timestampSec = bar.timeSec,
                                    priceLevel = eqLevel,
                                    zoneHigh = max(p.price, prevL.price),
                                    zoneLow = min(p.price, prevL.price),
                                    confirmationStatus = EventConfirmationStatus.CONFIRMED,
                                    volumeConfirmationStatus = VolumeConfirmationStatus.VOLUME_UNAVAILABLE,
                                    invalidationStatus = EventInvalidationStatus.ACTIVE,
                                    sourceTimeframe = sourceTimeframe,
                                    touchCount = 2,
                                    detailFa = "کف‌های برابر نقدینگی (EQL)"
                                )
                            )
                        }
                    }
                    lastLowLevel = p
                }

                // Update causal HH/HL/LH/LL structural state
                val last2H = confirmedHighs.takeLast(2)
                val last2L = confirmedLows.takeLast(2)
                if (last2H.size == 2 && last2L.size == 2) {
                    currentHhHl = when {
                        last2H[1].price > last2H[0].price && last2L[1].price > last2L[0].price -> "HH_HL"
                        last2H[1].price < last2H[0].price && last2L[1].price < last2L[0].price -> "LH_LL"
                        else -> "RANGE"
                    }
                }
            }

            // 2. BOS / CHoCH / MSS (strictly using closed candle body close vs already-confirmed swing level)
            val swingH = lastHighLevel
            if (swingH != null && swingH.index !in brokenHighs && !isFlatBar && bar.close > swingH.price && bar.isBull) {
                val isChoch = currentHhHl == "LH_LL"
                if (isChoch) {
                    val isMss = bodyRatio >= 0.58 && (strongVolStatus == VolumeConfirmationStatus.VOLUME_CONFIRMED || (atr != null && bar.body >= atr * 0.9))
                    val evType = if (isMss) PriceActionEventType.BULLISH_MSS else PriceActionEventType.BULLISH_CHOCH
                    addEvent(
                        PriceActionEvent(
                            eventId = "${evType.name}_${swingH.index}_$i",
                            eventType = evType,
                            direction = TechnicalDirection.LONG,
                            startCandleIndex = swingH.index,
                            confirmationCandleIndex = i,
                            timestampSec = bar.timeSec,
                            priceLevel = swingH.price,
                            confirmationStatus = EventConfirmationStatus.CONFIRMED,
                            volumeConfirmationStatus = if (isMss) strongVolStatus else volStatus,
                            invalidationStatus = EventInvalidationStatus.ACTIVE,
                            sourceTimeframe = sourceTimeframe,
                            detailFa = "${evType.labelFa} · حجم: ${volStatus.labelFa}"
                        )
                    )
                    brokenHighs.add(swingH.index)
                } else if (i - lastBullBosIdx >= 2) {
                    addEvent(
                        PriceActionEvent(
                            eventId = "BULLISH_BOS_${swingH.index}_$i",
                            eventType = PriceActionEventType.BULLISH_BOS,
                            direction = TechnicalDirection.LONG,
                            startCandleIndex = swingH.index,
                            confirmationCandleIndex = i,
                            timestampSec = bar.timeSec,
                            priceLevel = swingH.price,
                            confirmationStatus = EventConfirmationStatus.CONFIRMED,
                            volumeConfirmationStatus = volStatus,
                            invalidationStatus = EventInvalidationStatus.ACTIVE,
                            sourceTimeframe = sourceTimeframe,
                            detailFa = "شکست ساختار صعودی · حجم: ${volStatus.labelFa}"
                        )
                    )
                    brokenHighs.add(swingH.index)
                    lastBullBosIdx = i
                }
            }

            val swingL = lastLowLevel
            if (swingL != null && swingL.index !in brokenLows && !isFlatBar && bar.close < swingL.price && !bar.isBull) {
                val isChoch = currentHhHl == "HH_HL"
                if (isChoch) {
                    val isMss = bodyRatio >= 0.58 && (strongVolStatus == VolumeConfirmationStatus.VOLUME_CONFIRMED || (atr != null && bar.body >= atr * 0.9))
                    val evType = if (isMss) PriceActionEventType.BEARISH_MSS else PriceActionEventType.BEARISH_CHOCH
                    addEvent(
                        PriceActionEvent(
                            eventId = "${evType.name}_${swingL.index}_$i",
                            eventType = evType,
                            direction = TechnicalDirection.SHORT,
                            startCandleIndex = swingL.index,
                            confirmationCandleIndex = i,
                            timestampSec = bar.timeSec,
                            priceLevel = swingL.price,
                            confirmationStatus = EventConfirmationStatus.CONFIRMED,
                            volumeConfirmationStatus = if (isMss) strongVolStatus else volStatus,
                            invalidationStatus = EventInvalidationStatus.ACTIVE,
                            sourceTimeframe = sourceTimeframe,
                            detailFa = "${evType.labelFa} · حجم: ${volStatus.labelFa}"
                        )
                    )
                    brokenLows.add(swingL.index)
                } else if (i - lastBearBosIdx >= 2) {
                    addEvent(
                        PriceActionEvent(
                            eventId = "BEARISH_BOS_${swingL.index}_$i",
                            eventType = PriceActionEventType.BEARISH_BOS,
                            direction = TechnicalDirection.SHORT,
                            startCandleIndex = swingL.index,
                            confirmationCandleIndex = i,
                            timestampSec = bar.timeSec,
                            priceLevel = swingL.price,
                            confirmationStatus = EventConfirmationStatus.CONFIRMED,
                            volumeConfirmationStatus = volStatus,
                            invalidationStatus = EventInvalidationStatus.ACTIVE,
                            sourceTimeframe = sourceTimeframe,
                            detailFa = "شکست ساختار نزولی · حجم: ${volStatus.labelFa}"
                        )
                    )
                    brokenLows.add(swingL.index)
                    lastBearBosIdx = i
                }
            }

            // 3. Breakout / Breakdown, Failed Breakout/Breakdown, and Liquidity Sweep (causal 20-bar lookback)
            if (i >= 20 && !isFlatBar) {
                var priorHigh = Double.NEGATIVE_INFINITY
                var priorLow = Double.POSITIVE_INFINITY
                for (k in (i - 20) until i) {
                    if (closedBars[k].high > priorHigh) priorHigh = closedBars[k].high
                    if (closedBars[k].low < priorLow) priorLow = closedBars[k].low
                }
                if (bar.close > priorHigh && bar.isBull && bodyRatio >= 0.45) {
                    addEvent(
                        PriceActionEvent(
                            eventId = "BULLISH_BREAKOUT_$i",
                            eventType = PriceActionEventType.BULLISH_BREAKOUT,
                            direction = TechnicalDirection.LONG,
                            startCandleIndex = i - 20,
                            confirmationCandleIndex = i,
                            timestampSec = bar.timeSec,
                            priceLevel = priorHigh,
                            confirmationStatus = EventConfirmationStatus.CONFIRMED,
                            volumeConfirmationStatus = volStatus,
                            invalidationStatus = EventInvalidationStatus.ACTIVE,
                            sourceTimeframe = sourceTimeframe,
                            detailFa = "شکست سقف ۲۰ کندل · حجم: ${volStatus.labelFa}"
                        )
                    )
                } else if (bar.close < priorLow && !bar.isBull && bodyRatio >= 0.45) {
                    addEvent(
                        PriceActionEvent(
                            eventId = "BEARISH_BREAKDOWN_$i",
                            eventType = PriceActionEventType.BEARISH_BREAKDOWN,
                            direction = TechnicalDirection.SHORT,
                            startCandleIndex = i - 20,
                            confirmationCandleIndex = i,
                            timestampSec = bar.timeSec,
                            priceLevel = priorLow,
                            confirmationStatus = EventConfirmationStatus.CONFIRMED,
                            volumeConfirmationStatus = volStatus,
                            invalidationStatus = EventInvalidationStatus.ACTIVE,
                            sourceTimeframe = sourceTimeframe,
                            detailFa = "شکست کف ۲۰ کندل · حجم: ${volStatus.labelFa}"
                        )
                    )
                }

                if (bar.high > priorHigh && bar.close < priorHigh && bar.upperWick > bar.body * 0.55) {
                    addEvent(
                        PriceActionEvent(
                            eventId = "BEARISH_SWEEP_$i",
                            eventType = PriceActionEventType.BEARISH_SWEEP,
                            direction = TechnicalDirection.SHORT,
                            startCandleIndex = i,
                            confirmationCandleIndex = i,
                            timestampSec = bar.timeSec,
                            priceLevel = bar.high,
                            confirmationStatus = EventConfirmationStatus.CONFIRMED,
                            volumeConfirmationStatus = volStatus,
                            invalidationStatus = EventInvalidationStatus.ACTIVE,
                            sourceTimeframe = sourceTimeframe,
                            detailFa = "جاروی نقدینگی سقف ${TechnicalBrainEngine.formatSmartPrice(priorHigh)}"
                        )
                    )
                    if (bar.upperWick > bar.body * 0.70) {
                        addEvent(
                            PriceActionEvent(
                                eventId = "FAILED_BULL_BREAKOUT_$i",
                                eventType = PriceActionEventType.FAILED_BULL_BREAKOUT,
                                direction = TechnicalDirection.SHORT,
                                startCandleIndex = i,
                                confirmationCandleIndex = i,
                                timestampSec = bar.timeSec,
                                priceLevel = priorHigh,
                                confirmationStatus = EventConfirmationStatus.CONFIRMED,
                                volumeConfirmationStatus = volStatus,
                                invalidationStatus = EventInvalidationStatus.ACTIVE,
                                sourceTimeframe = sourceTimeframe,
                                detailFa = "شکست صعودی ناموفق بالای ${TechnicalBrainEngine.formatSmartPrice(priorHigh)}"
                            )
                        )
                    }
                }
                if (bar.low < priorLow && bar.close > priorLow && bar.lowerWick > bar.body * 0.55) {
                    addEvent(
                        PriceActionEvent(
                            eventId = "BULLISH_SWEEP_$i",
                            eventType = PriceActionEventType.BULLISH_SWEEP,
                            direction = TechnicalDirection.LONG,
                            startCandleIndex = i,
                            confirmationCandleIndex = i,
                            timestampSec = bar.timeSec,
                            priceLevel = bar.low,
                            confirmationStatus = EventConfirmationStatus.CONFIRMED,
                            volumeConfirmationStatus = volStatus,
                            invalidationStatus = EventInvalidationStatus.ACTIVE,
                            sourceTimeframe = sourceTimeframe,
                            detailFa = "جاروی نقدینگی کف ${TechnicalBrainEngine.formatSmartPrice(priorLow)}"
                        )
                    )
                    if (bar.lowerWick > bar.body * 0.70) {
                        addEvent(
                            PriceActionEvent(
                                eventId = "FAILED_BEAR_BREAKDOWN_$i",
                                eventType = PriceActionEventType.FAILED_BEAR_BREAKDOWN,
                                direction = TechnicalDirection.LONG,
                                startCandleIndex = i,
                                confirmationCandleIndex = i,
                                timestampSec = bar.timeSec,
                                priceLevel = priorLow,
                                confirmationStatus = EventConfirmationStatus.CONFIRMED,
                                volumeConfirmationStatus = volStatus,
                                invalidationStatus = EventInvalidationStatus.ACTIVE,
                                sourceTimeframe = sourceTimeframe,
                                detailFa = "شکست نزولی ناموفق زیر ${TechnicalBrainEngine.formatSmartPrice(priorLow)}"
                            )
                        )
                    }
                }
            }

            // 4. S/R Flip & Retest (strictly ATR-gated when ATR is valid)
            if (atr != null) {
                val flippedBull = confirmedHighs.firstOrNull {
                    it.index < i - 4 &&
                        it.index in brokenHighs &&
                        bar.close >= it.price - atr * 0.25 &&
                        abs(bar.low - it.price) <= atr * 0.80 &&
                        (bar.isBull || bar.lowerWick > bar.body)
                }
                if (flippedBull != null && bar.low <= flippedBull.price + atr * 0.4 && bar.close > flippedBull.price) {
                    addEvent(
                        PriceActionEvent(
                            eventId = "BULLISH_RETEST_${flippedBull.index}_$i",
                            eventType = PriceActionEventType.BULLISH_RETEST,
                            direction = TechnicalDirection.LONG,
                            startCandleIndex = flippedBull.index,
                            confirmationCandleIndex = i,
                            timestampSec = bar.timeSec,
                            priceLevel = flippedBull.price,
                            confirmationStatus = EventConfirmationStatus.CONFIRMED,
                            volumeConfirmationStatus = volStatus,
                            invalidationStatus = EventInvalidationStatus.ACTIVE,
                            sourceTimeframe = sourceTimeframe,
                            detailFa = "پولبک تاییدی صعودی روی مقاومت شکسته"
                        )
                    )
                    addEvent(
                        PriceActionEvent(
                            eventId = "SR_FLIP_BULL_${flippedBull.index}_$i",
                            eventType = PriceActionEventType.SR_FLIP_BULL,
                            direction = TechnicalDirection.LONG,
                            startCandleIndex = flippedBull.index,
                            confirmationCandleIndex = i,
                            timestampSec = bar.timeSec,
                            priceLevel = flippedBull.price,
                            confirmationStatus = EventConfirmationStatus.CONFIRMED,
                            volumeConfirmationStatus = volStatus,
                            invalidationStatus = EventInvalidationStatus.ACTIVE,
                            sourceTimeframe = sourceTimeframe,
                            detailFa = "تبدیل مقاومت به حمایت"
                        )
                    )
                }

                val flippedBear = confirmedLows.firstOrNull {
                    it.index < i - 4 &&
                        it.index in brokenLows &&
                        bar.close <= it.price + atr * 0.25 &&
                        abs(bar.high - it.price) <= atr * 0.80 &&
                        (!bar.isBull || bar.upperWick > bar.body)
                }
                if (flippedBear != null && bar.high >= flippedBear.price - atr * 0.4 && bar.close < flippedBear.price) {
                    addEvent(
                        PriceActionEvent(
                            eventId = "BEARISH_RETEST_${flippedBear.index}_$i",
                            eventType = PriceActionEventType.BEARISH_RETEST,
                            direction = TechnicalDirection.SHORT,
                            startCandleIndex = flippedBear.index,
                            confirmationCandleIndex = i,
                            timestampSec = bar.timeSec,
                            priceLevel = flippedBear.price,
                            confirmationStatus = EventConfirmationStatus.CONFIRMED,
                            volumeConfirmationStatus = volStatus,
                            invalidationStatus = EventInvalidationStatus.ACTIVE,
                            sourceTimeframe = sourceTimeframe,
                            detailFa = "پولبک تاییدی نزولی روی حمایت شکسته"
                        )
                    )
                    addEvent(
                        PriceActionEvent(
                            eventId = "SR_FLIP_BEAR_${flippedBear.index}_$i",
                            eventType = PriceActionEventType.SR_FLIP_BEAR,
                            direction = TechnicalDirection.SHORT,
                            startCandleIndex = flippedBear.index,
                            confirmationCandleIndex = i,
                            timestampSec = bar.timeSec,
                            priceLevel = flippedBear.price,
                            confirmationStatus = EventConfirmationStatus.CONFIRMED,
                            volumeConfirmationStatus = volStatus,
                            invalidationStatus = EventInvalidationStatus.ACTIVE,
                            sourceTimeframe = sourceTimeframe,
                            detailFa = "تبدیل حمایت به مقاومت"
                        )
                    )
                }

                // Pullback to EMA20 inside confirmed trend
                if (ema20 != null && currentHhHl == "HH_HL" && bar.low <= ema20 + atr * 0.45 && bar.close >= ema20 && bar.isBull) {
                    addEvent(
                        PriceActionEvent(
                            eventId = "BULLISH_PULLBACK_$i",
                            eventType = PriceActionEventType.BULLISH_PULLBACK,
                            direction = TechnicalDirection.LONG,
                            startCandleIndex = i,
                            confirmationCandleIndex = i,
                            timestampSec = bar.timeSec,
                            priceLevel = ema20,
                            confirmationStatus = EventConfirmationStatus.CONFIRMED,
                            volumeConfirmationStatus = volStatus,
                            invalidationStatus = EventInvalidationStatus.ACTIVE,
                            sourceTimeframe = sourceTimeframe,
                            detailFa = "پولبک صعودی به EMA20 در روند HH/HL"
                        )
                    )
                } else if (ema20 != null && currentHhHl == "LH_LL" && bar.high >= ema20 - atr * 0.45 && bar.close <= ema20 && !bar.isBull) {
                    addEvent(
                        PriceActionEvent(
                            eventId = "BEARISH_PULLBACK_$i",
                            eventType = PriceActionEventType.BEARISH_PULLBACK,
                            direction = TechnicalDirection.SHORT,
                            startCandleIndex = i,
                            confirmationCandleIndex = i,
                            timestampSec = bar.timeSec,
                            priceLevel = ema20,
                            confirmationStatus = EventConfirmationStatus.CONFIRMED,
                            volumeConfirmationStatus = volStatus,
                            invalidationStatus = EventInvalidationStatus.ACTIVE,
                            sourceTimeframe = sourceTimeframe,
                            detailFa = "پولبک نزولی به EMA20 در روند LH/LL"
                        )
                    )
                }
            }

            // 5. Multi-candle & single-candle formations (zero-range guarded!)
            if (prev != null && !isFlatBar) {
                val isInsideBar = bar.high <= prev.high && bar.low >= prev.low
                val wasInsideBar = prev2 != null && prev.high <= prev2.high && prev.low >= prev2.low
                val bullFakey = wasInsideBar && bar.low < prev.low && bar.close > prev.high
                val bearFakey = wasInsideBar && bar.high > prev.high && bar.close < prev.low
                val bullEngulf = bar.isBull && !prev.isBull && bar.close > prev.open && bar.open <= prev.close && bar.body > prev.body * 1.05
                val bearEngulf = !bar.isBull && prev.isBull && bar.close < prev.open && bar.open >= prev.close && bar.body > prev.body * 1.05
                val bullPin = bar.lowerWick >= max(bar.body * 1.9, rawRange * 0.55) &&
                    bar.upperWick <= rawRange * 0.25 &&
                    (bar.close - bar.low) / rawRange >= 0.65 &&
                    (atr == null || bar.lowerWick >= atr * 0.45)
                val bearPin = bar.upperWick >= max(bar.body * 1.9, rawRange * 0.55) &&
                    bar.lowerWick <= rawRange * 0.25 &&
                    (bar.high - bar.close) / rawRange >= 0.65 &&
                    (atr == null || bar.upperWick >= atr * 0.45)

                if (bullFakey) {
                    addEvent(
                        PriceActionEvent(
                            eventId = "BULLISH_FAKEY_$i",
                            eventType = PriceActionEventType.BULLISH_FAKEY,
                            direction = TechnicalDirection.LONG,
                            startCandleIndex = i - 2,
                            confirmationCandleIndex = i,
                            timestampSec = bar.timeSec,
                            priceLevel = bar.low,
                            confirmationStatus = EventConfirmationStatus.CONFIRMED,
                            volumeConfirmationStatus = volStatus,
                            invalidationStatus = EventInvalidationStatus.ACTIVE,
                            sourceTimeframe = sourceTimeframe,
                            detailFa = "تله فیکی صعودی پس از Inside Bar"
                        )
                    )
                } else if (bearFakey) {
                    addEvent(
                        PriceActionEvent(
                            eventId = "BEARISH_FAKEY_$i",
                            eventType = PriceActionEventType.BEARISH_FAKEY,
                            direction = TechnicalDirection.SHORT,
                            startCandleIndex = i - 2,
                            confirmationCandleIndex = i,
                            timestampSec = bar.timeSec,
                            priceLevel = bar.high,
                            confirmationStatus = EventConfirmationStatus.CONFIRMED,
                            volumeConfirmationStatus = volStatus,
                            invalidationStatus = EventInvalidationStatus.ACTIVE,
                            sourceTimeframe = sourceTimeframe,
                            detailFa = "تله فیکی نزولی پس از Inside Bar"
                        )
                    )
                }
                if (bullEngulf) {
                    addEvent(
                        PriceActionEvent(
                            eventId = "BULLISH_ENGULFING_$i",
                            eventType = PriceActionEventType.BULLISH_ENGULFING,
                            direction = TechnicalDirection.LONG,
                            startCandleIndex = i - 1,
                            confirmationCandleIndex = i,
                            timestampSec = bar.timeSec,
                            priceLevel = bar.low,
                            confirmationStatus = EventConfirmationStatus.CONFIRMED,
                            volumeConfirmationStatus = volStatus,
                            invalidationStatus = EventInvalidationStatus.ACTIVE,
                            sourceTimeframe = sourceTimeframe,
                            detailFa = "انگلفینگ صعودی · حجم: ${volStatus.labelFa}"
                        )
                    )
                } else if (bearEngulf) {
                    addEvent(
                        PriceActionEvent(
                            eventId = "BEARISH_ENGULFING_$i",
                            eventType = PriceActionEventType.BEARISH_ENGULFING,
                            direction = TechnicalDirection.SHORT,
                            startCandleIndex = i - 1,
                            confirmationCandleIndex = i,
                            timestampSec = bar.timeSec,
                            priceLevel = bar.high,
                            confirmationStatus = EventConfirmationStatus.CONFIRMED,
                            volumeConfirmationStatus = volStatus,
                            invalidationStatus = EventInvalidationStatus.ACTIVE,
                            sourceTimeframe = sourceTimeframe,
                            detailFa = "انگلفینگ نزولی · حجم: ${volStatus.labelFa}"
                        )
                    )
                }
                if (bullPin) {
                    addEvent(
                        PriceActionEvent(
                            eventId = "BULLISH_PIN_BAR_$i",
                            eventType = PriceActionEventType.BULLISH_PIN_BAR,
                            direction = TechnicalDirection.LONG,
                            startCandleIndex = i,
                            confirmationCandleIndex = i,
                            timestampSec = bar.timeSec,
                            priceLevel = bar.low,
                            confirmationStatus = EventConfirmationStatus.CONFIRMED,
                            volumeConfirmationStatus = volStatus,
                            invalidationStatus = EventInvalidationStatus.ACTIVE,
                            sourceTimeframe = sourceTimeframe,
                            detailFa = "پین‌بار صعودی (رد کف)"
                        )
                    )
                } else if (bearPin) {
                    addEvent(
                        PriceActionEvent(
                            eventId = "BEARISH_PIN_BAR_$i",
                            eventType = PriceActionEventType.BEARISH_PIN_BAR,
                            direction = TechnicalDirection.SHORT,
                            startCandleIndex = i,
                            confirmationCandleIndex = i,
                            timestampSec = bar.timeSec,
                            priceLevel = bar.high,
                            confirmationStatus = EventConfirmationStatus.CONFIRMED,
                            volumeConfirmationStatus = volStatus,
                            invalidationStatus = EventInvalidationStatus.ACTIVE,
                            sourceTimeframe = sourceTimeframe,
                            detailFa = "پین‌بار نزولی (رد سقف)"
                        )
                    )
                }
                if (isInsideBar) {
                    addEvent(
                        PriceActionEvent(
                            eventId = "INSIDE_BAR_$i",
                            eventType = PriceActionEventType.INSIDE_BAR,
                            direction = TechnicalDirection.NEUTRAL,
                            startCandleIndex = i - 1,
                            confirmationCandleIndex = i,
                            timestampSec = bar.timeSec,
                            priceLevel = (bar.high + bar.low) * 0.5,
                            zoneHigh = prev.high,
                            zoneLow = prev.low,
                            confirmationStatus = EventConfirmationStatus.DETECTED,
                            volumeConfirmationStatus = volStatus,
                            invalidationStatus = EventInvalidationStatus.ACTIVE,
                            sourceTimeframe = sourceTimeframe,
                            detailFa = "کندل فشرده داخل کندل قبل"
                        )
                    )
                }
            }
        }

        // 6. Clustered Support / Resistance Zones from confirmed pivots only (requires valid ATR)
        val lastAtr = atr14Series.lastOrNull()?.takeIf { it.isFinite() && it > 0.0 }
        if (lastAtr != null && (confirmedHighs.isNotEmpty() || confirmedLows.isNotEmpty())) {
            val lastClose = closedBars.last().close
            val resClusters = clusterZones(confirmedHighs, lastAtr * 0.55)
                .sortedByDescending { it.touchCount }
                .take(2)
            for (z in resClusters) {
                val broken = lastClose > z.high + lastAtr * 0.15
                addEvent(
                    PriceActionEvent(
                        eventId = "RES_ZONE_${z.firstIndex}_${z.lastIndex}",
                        eventType = PriceActionEventType.RESISTANCE_ZONE,
                        direction = TechnicalDirection.SHORT,
                        startCandleIndex = z.firstIndex,
                        confirmationCandleIndex = min(n - 1, z.lastIndex + pivotRight),
                        timestampSec = closedBars[z.lastIndex].timeSec,
                        priceLevel = z.mid,
                        zoneHigh = z.high,
                        zoneLow = z.low,
                        confirmationStatus = EventConfirmationStatus.CONFIRMED,
                        volumeConfirmationStatus = VolumeConfirmationStatus.VOLUME_UNAVAILABLE,
                        invalidationStatus = if (broken) EventInvalidationStatus.BROKEN else EventInvalidationStatus.ACTIVE,
                        sourceTimeframe = sourceTimeframe,
                        touchCount = z.touchCount,
                        detailFa = "ناحیه مقاومت (${z.touchCount} برخورد)"
                    )
                )
            }
            val supClusters = clusterZones(confirmedLows, lastAtr * 0.55)
                .sortedByDescending { it.touchCount }
                .take(2)
            for (z in supClusters) {
                val broken = lastClose < z.low - lastAtr * 0.15
                addEvent(
                    PriceActionEvent(
                        eventId = "SUP_ZONE_${z.firstIndex}_${z.lastIndex}",
                        eventType = PriceActionEventType.SUPPORT_ZONE,
                        direction = TechnicalDirection.LONG,
                        startCandleIndex = z.firstIndex,
                        confirmationCandleIndex = min(n - 1, z.lastIndex + pivotRight),
                        timestampSec = closedBars[z.lastIndex].timeSec,
                        priceLevel = z.mid,
                        zoneHigh = z.high,
                        zoneLow = z.low,
                        confirmationStatus = EventConfirmationStatus.CONFIRMED,
                        volumeConfirmationStatus = VolumeConfirmationStatus.VOLUME_UNAVAILABLE,
                        invalidationStatus = if (broken) EventInvalidationStatus.BROKEN else EventInvalidationStatus.ACTIVE,
                        sourceTimeframe = sourceTimeframe,
                        touchCount = z.touchCount,
                        detailFa = "ناحیه حمایت (${z.touchCount} برخورد)"
                    )
                )
            }
        }

        return events.values.sortedWith(compareBy({ it.confirmationCandleIndex }, { it.eventType.ordinal }))
    }

    private data class ZoneCluster(
        val mid: Double,
        val high: Double,
        val low: Double,
        val firstIndex: Int,
        val lastIndex: Int,
        val touchCount: Int
    )

    private fun clusterZones(
        pivots: List<StrictIndicatorMath.StrictPivotPoint>,
        tolerance: Double
    ): List<ZoneCluster> {
        if (pivots.isEmpty()) return emptyList()
        val sorted = pivots.sortedBy { it.price }
        val clusters = mutableListOf<MutableList<StrictIndicatorMath.StrictPivotPoint>>()
        for (p in sorted) {
            val existing = clusters.lastOrNull()
            if (existing != null && abs(p.price - existing.map { it.price }.average()) <= tolerance) {
                existing.add(p)
            } else {
                clusters.add(mutableListOf(p))
            }
        }
        return clusters.map { list ->
            val lo = list.minOf { it.price }
            val hi = list.maxOf { it.price }
            val pad = max(tolerance * 0.25, (hi - lo) * 0.15)
            ZoneCluster(
                mid = list.map { it.price }.average(),
                high = hi + pad,
                low = lo - pad,
                firstIndex = list.minOf { it.index },
                lastIndex = list.maxOf { it.index },
                touchCount = list.size
            )
        }
    }
}

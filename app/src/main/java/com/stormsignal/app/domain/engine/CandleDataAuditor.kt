package com.stormsignal.app.domain.engine

import com.stormsignal.app.domain.model.Candle
import com.stormsignal.app.domain.model.DataContract
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Centralized OHLCV Candle Data Auditor (Stage 1 / Non-Repainting Data Integrity Gate).
 *
 * Enforces:
 * - Strict closed-candle separation (`timeSec + intervalSec <= nowSec`).
 * - Rejection of NaN/Infinity, negative volume, invalid OHLC geometry, and extreme exchange flash-spikes.
 * - Exact UTC boundary alignment auditing across 15m, 1h, 4h, 1d, and 1w (Monday 00:00 UTC).
 * - Separate tracking of recent gaps & recent zero-volume stalls so `DataContract.isHighIntegrityForHunt`
 *   blocks hunting on degraded feeds without being falsely locked by months-old historical gaps.
 */
object CandleDataAuditor {

    const val MIN_CLOSED_BARS_FOR_ANALYSIS = 30
    const val CROSS_EXCHANGE_DISCREPANCY_THRESHOLD_PCT = 3.0
    const val MAX_VALID_HIGH_LOW_RATIO = 10.0
    const val CORRUPT_CLOSE_JUMP_RATIO = 2.50 // >250% single-bar close jump flagged as anomalous spike
    private const val MONDAY_EPOCH_OFFSET_SEC = 345_600L // 1970-01-05 00:00:00 UTC (first Monday after Unix epoch)

    data class AuditResult(
        val bars: List<Candle>,
        val closedBars: List<Candle>,
        val formingBar: Candle?,
        val contract: DataContract
    )

    fun intervalToSeconds(interval: String): Long = when (interval.trim().lowercase(Locale.US)) {
        "1m" -> 60L
        "5m" -> 300L
        "15m" -> 900L
        "30m" -> 1_800L
        "1h" -> 3_600L
        "4h" -> 14_400L
        "6h" -> 21_600L
        "12h" -> 43_200L
        "1d" -> 86_400L
        "1w" -> 604_800L
        else -> 3_600L
    }

    fun isBoundaryAligned(timeSec: Long, interval: String): Boolean {
        if (timeSec <= 0L) return false
        return when (interval.trim().lowercase(Locale.US)) {
            "15m" -> timeSec % 900L == 0L
            "1h" -> timeSec % 3_600L == 0L
            "4h" -> timeSec % 14_400L == 0L
            "1d" -> timeSec % 86_400L == 0L
            "1w" -> {
                val shifted = timeSec - MONDAY_EPOCH_OFFSET_SEC
                val mod = ((shifted % 604_800L) + 604_800L) % 604_800L
                mod == 0L
            }
            else -> true
        }
    }

    fun isValidOhlc(c: Candle): Boolean {
        return c.timeSec > 0L &&
            c.open.isFinite() && c.high.isFinite() && c.low.isFinite() && c.close.isFinite() &&
            c.open > 0.0 && c.high > 0.0 && c.low > 0.0 && c.close > 0.0 &&
            c.high >= c.low &&
            c.high >= max(c.open, c.close) &&
            c.low <= min(c.open, c.close)
    }

    fun audit(
        interval: String,
        source: String,
        rawCandles: List<Candle>,
        nowSec: Long = System.currentTimeMillis() / 1000L,
        crossExchangeSpreadPct: Double? = null,
        crossExchangeSpreadLimitPct: Double = CROSS_EXCHANGE_DISCREPANCY_THRESHOLD_PCT,
        isCommodityFeed: Boolean = source.startsWith("YAHOO", ignoreCase = true),
        isProxyInstrument: Boolean = false,
        proxyAssetLabel: String = ""
    ): AuditResult {
        val normInterval = interval.trim().lowercase(Locale.US)
        val intervalSec = intervalToSeconds(normInterval)
        val allowMissingVolume = source.startsWith("YAHOO", ignoreCase = true)
        val notes = mutableListOf<String>()

        if (isProxyInstrument && proxyAssetLabel.isNotBlank()) {
            notes.add("دارایی جایگزین (Proxy): $proxyAssetLabel")
        }

        var nanOrInfCount = 0
        var negativeVolumeCount = 0
        var rejectedInvalidOhlcCount = 0
        var missingVolumeInputCount = 0
        var corruptSpikeCount = 0

        val validBars = ArrayList<Candle>(rawCandles.size)
        for (c in rawCandles) {
            val ohlcFinite = c.open.isFinite() && c.high.isFinite() && c.low.isFinite() && c.close.isFinite()
            val volFinite = c.volume.isFinite()
            if (!ohlcFinite || (!volFinite && !allowMissingVolume)) {
                nanOrInfCount++
                continue
            }
            if (volFinite && c.volume < 0.0) {
                negativeVolumeCount++
                continue
            }
            if (!isValidOhlc(c)) {
                rejectedInvalidOhlcCount++
                continue
            }
            if ((c.high / c.low) > MAX_VALID_HIGH_LOW_RATIO) {
                corruptSpikeCount++
                continue
            }
            if (!volFinite) missingVolumeInputCount++
            validBars.add(c)
        }

        // Deduplicate by timestamp (keeping latest occurrence) and sort chronologically
        val byTime = LinkedHashMap<Long, Candle>(validBars.size)
        for (c in validBars) byTime[c.timeSec] = c
        val duplicateTimestampsRemoved = (validBars.size - byTime.size).coerceAtLeast(0)
        val cleaned = byTime.values.sortedBy { it.timeSec }

        // Flag anomalous single-bar close jumps in cleaned sequence
        for (i in 1 until cleaned.size) {
            val prevClose = cleaned[i - 1].close
            val curClose = cleaned[i].close
            if (prevClose > 0.0) {
                val jumpRatio = abs(curClose - prevClose) / prevClose
                if (jumpRatio > CORRUPT_CLOSE_JUMP_RATIO) {
                    corruptSpikeCount++
                }
            }
        }

        if (nanOrInfCount > 0) notes.add("حذف $nanOrInfCount کندل دارای مقدار NaN/Infinity")
        if (negativeVolumeCount > 0) notes.add("حذف $negativeVolumeCount کندل دارای حجم منفی")
        if (rejectedInvalidOhlcCount > 0) notes.add("حذف $rejectedInvalidOhlcCount کندل دارای ساختار OHLC نامعتبر")
        if (corruptSpikeCount > 0) notes.add("شناسایی $corruptSpikeCount اسپایک غیرعادی/مخدوش صرافی")
        if (missingVolumeInputCount > 0) notes.add("حجم ناموجود (NaN) در $missingVolumeInputCount کندل؛ موتورهای حجمی غیرفعال می‌شوند")

        var monotonicOk = true
        if (duplicateTimestampsRemoved > 0) {
            notes.add("کندل‌های دارای زمان تکراری پاکسازی شدند ($duplicateTimestampsRemoved)")
        }
        for (i in 1 until rawCandles.size) {
            if (rawCandles[i].timeSec <= rawCandles[i - 1].timeSec) {
                monotonicOk = false
                break
            }
        }

        // Strictly drop open/forming bar so live calculations never repaint
        val last = cleaned.lastOrNull()
        val isLastForming = last != null && (last.timeSec + intervalSec) > nowSec
        val formingBar = if (isLastForming) last else null
        val closedBars = if (isLastForming) cleaned.dropLast(1) else cleaned

        // Gap audit (both full history and recent 20-bar hunting window)
        var missingBars = 0
        var recentMissingBars = 0
        val gapTolerance = if (intervalSec >= 86_400L && isCommodityFeed) intervalSec * 4.5 else intervalSec * 1.5
        val recentStartIdx = max(1, closedBars.size - 20)
        for (i in 1 until closedBars.size) {
            val diff = closedBars[i].timeSec - closedBars[i - 1].timeSec
            if (diff <= 0L) {
                monotonicOk = false
            } else if (diff > gapTolerance) {
                val missed = if (intervalSec >= 86_400L && isCommodityFeed) {
                    ((diff.toDouble() / intervalSec) - 3.0).roundToInt().coerceIn(0, 60)
                } else {
                    ((diff.toDouble() / intervalSec) - 1.0).roundToInt().coerceIn(0, 60)
                }
                missingBars += missed
                if (i >= recentStartIdx) {
                    recentMissingBars += missed
                }
            }
        }
        if (recentMissingBars > 0) {
            notes.add("گپ زمانی در ۲۰ کندل اخیر ($recentMissingBars کندل گمشده)")
        }

        // Boundary alignment audit (UTC)
        var dailyBoundaryOk = true
        var boundaryAlignedOk = true
        if (!isCommodityFeed && closedBars.isNotEmpty()) {
            val misalignedCount = closedBars.count { !isBoundaryAligned(it.timeSec, normInterval) }
            if (misalignedCount > 0) {
                boundaryAlignedOk = false
                if (normInterval == "1d") {
                    dailyBoundaryOk = false
                    notes.add("عدم انطباق مرز 00:00 UTC در $misalignedCount کندل روزانه")
                } else if (normInterval in setOf("4h", "1w")) {
                    notes.add("عدم انطباق مرز UTC در $misalignedCount کندل $normInterval")
                }
            }
        }

        // Volume audit (full series + recent 10-bar stall detection)
        val missingVolCount = closedBars.count { !it.volume.isFinite() }
        val zeroVolCount = closedBars.count { it.volume.isFinite() && it.volume <= 0.0 }
        val recentZeroVolumeBars = closedBars.takeLast(10).count { !it.volume.isFinite() || it.volume <= 0.0 }
        val volumeOk = closedBars.isEmpty() ||
            (missingVolCount == 0 && (zeroVolCount.toDouble() / closedBars.size) <= 0.25)

        if (missingVolCount > 0) notes.add("حجم ناموجود (NaN) در $missingVolCount کندل بسته")
        if (closedBars.isNotEmpty() && (zeroVolCount.toDouble() / closedBars.size) > 0.25) {
            notes.add("حجم صفر غیرعادی در $zeroVolCount کندل")
        }
        if (recentZeroVolumeBars >= 3) {
            notes.add("توقف نقدینگی: $recentZeroVolumeBars کندل بدون حجم در ۱۰ کندل اخیر")
        }

        // Staleness audit
        val lastClosedSec = closedBars.lastOrNull()?.timeSec
        val maxStaleSec = if (isCommodityFeed) 86_400L * 5L else intervalSec * 4L
        val staleDataWarning = lastClosedSec != null && (nowSec - lastClosedSec) > maxStaleSec
        if (staleDataWarning) {
            notes.add("کندل‌های دریافت‌شده قدیمی/تاخیردار هستند")
        }

        val hasSpreadDiscrepancy = crossExchangeSpreadPct != null &&
            crossExchangeSpreadPct.isFinite() &&
            crossExchangeSpreadPct > crossExchangeSpreadLimitPct
        if (hasSpreadDiscrepancy) {
            notes.add("اختلاف قیمت بین صرافی‌ها: ${"%.2f".format(Locale.US, crossExchangeSpreadPct)}%")
        }

        val insufficientData = closedBars.size < MIN_CLOSED_BARS_FOR_ANALYSIS
        if (insufficientData) {
            notes.add("تعداد کندل بسته (${closedBars.size}) کمتر از حداقل استاندارد ($MIN_CLOSED_BARS_FOR_ANALYSIS) است")
        }

        // Composite integrity score (0.0 .. 1.0)
        val gapPenalty = (missingBars.toDouble() / max(cleaned.size, 1)).coerceAtMost(0.45)
        val countScore = if (insufficientData) {
            (closedBars.size.toDouble() / MIN_CLOSED_BARS_FOR_ANALYSIS.toDouble()) * 0.25
        } else {
            (closedBars.size.toDouble() / 120.0).coerceIn(0.35, 1.0)
        }
        val boundaryMult = if (dailyBoundaryOk && boundaryAlignedOk) 1.0 else 0.85
        val volumeMult = if (volumeOk && recentZeroVolumeBars < 3) 1.0 else 0.78
        val staleMult = if (staleDataWarning) 0.78 else 1.0
        val spikeMult = if (corruptSpikeCount == 0) 1.0 else (1.0 - min(0.35, corruptSpikeCount * 0.15))
        val discrepancyMult = if (hasSpreadDiscrepancy) 0.85 else 1.0

        val integrity = (
            (1.0 - gapPenalty) *
                countScore *
                (if (monotonicOk) 1.0 else 0.75) *
                boundaryMult *
                volumeMult *
                staleMult *
                spikeMult *
                discrepancyMult
            ).coerceIn(0.0, 1.0)

        val contract = DataContract(
            source = source,
            interval = normInterval,
            rawBars = rawCandles.size,
            closedBarsCount = closedBars.size,
            droppedFormingBar = isLastForming,
            missingBars = missingBars,
            monotonicOk = monotonicOk,
            integrityScore = integrity,
            fetchedAtMs = nowSec * 1000L,
            crossExchangeSpreadPct = crossExchangeSpreadPct,
            staleDataWarning = staleDataWarning,
            dailyBoundaryOk = dailyBoundaryOk,
            volumeOk = volumeOk,
            insufficientData = insufficientData,
            providerNotes = notes,
            rejectedInvalidOhlcCount = rejectedInvalidOhlcCount,
            nanOrInfCount = nanOrInfCount,
            negativeVolumeCount = negativeVolumeCount,
            duplicateTimestampsRemoved = duplicateTimestampsRemoved,
            missingVolumeCount = missingVolCount,
            isProxyInstrument = isProxyInstrument,
            proxyAssetLabel = proxyAssetLabel,
            corruptSpikeCount = corruptSpikeCount,
            recentMissingBars = recentMissingBars,
            recentZeroVolumeBars = recentZeroVolumeBars,
            boundaryAlignedOk = boundaryAlignedOk,
            crossExchangeSpreadLimitPct = crossExchangeSpreadLimitPct
        )

        return AuditResult(
            bars = cleaned,
            closedBars = closedBars,
            formingBar = formingBar,
            contract = contract
        )
    }
}

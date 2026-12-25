package com.stormsignal.app.domain.engine

import com.stormsignal.app.domain.model.Candle
import java.util.Locale

/**
 * Zero-Lookahead UTC Time-Alignment & Higher-Timeframe Aggregation Utility (Stage 2).
 *
 * Guarantees:
 * - A higher-timeframe or cross-asset bar is visible at `decisionCloseSec` ONLY when its full
 *   candle close timestamp satisfies `bar.timeSec + intervalSec <= decisionCloseSec`.
 * - Local UTC daily (`00:00 UTC`) and weekly (`Monday 00:00 UTC`) rollups emit ONLY strictly
 *   completed buckets with full bar coverage (never partial forming days/weeks).
 * - Never fabricates missing volume: any NaN/negative bar inside a bucket propagates `Double.NaN`.
 */
object UtcTimeAlignment {

    private const val DAY_SEC = 86_400L
    private const val WEEK_SEC = 604_800L
    private const val MONDAY_EPOCH_OFFSET_SEC = 345_600L // 1970-01-05 00:00:00 UTC

    fun utcDayBucketStart(timeSec: Long): Long =
        Math.floorDiv(timeSec, DAY_SEC) * DAY_SEC

    fun utcWeekBucketStart(timeSec: Long): Long {
        val shifted = timeSec - MONDAY_EPOCH_OFFSET_SEC
        val weekIndex = Math.floorDiv(shifted, WEEK_SEC)
        return weekIndex * WEEK_SEC + MONDAY_EPOCH_OFFSET_SEC
    }

    fun isBarClosedAt(barOpenSec: Long, interval: String, decisionCloseSec: Long): Boolean {
        if (barOpenSec <= 0L || decisionCloseSec <= 0L) return false
        val stepSec = CandleDataAuditor.intervalToSeconds(interval)
        return (barOpenSec + stepSec) <= decisionCloseSec
    }

    /**
     * Returns only valid candles from [bars] whose CLOSE timestamp is strictly `<= decisionCloseSec`.
     * Prevents look-ahead leakage when slicing BTC or higher-timeframe bars during replay/backtest.
     */
    fun sliceClosedAt(
        bars: List<Candle>?,
        interval: String,
        decisionCloseSec: Long
    ): List<Candle> {
        if (bars.isNullOrEmpty() || decisionCloseSec <= 0L) return emptyList()
        val stepSec = CandleDataAuditor.intervalToSeconds(interval)
        val byTime = LinkedHashMap<Long, Candle>(bars.size)
        for (c in bars) {
            if (c.timeSec > 0L && (c.timeSec + stepSec) <= decisionCloseSec && CandleDataAuditor.isValidOhlc(c)) {
                byTime[c.timeSec] = c
            }
        }
        return byTime.values.sortedBy { it.timeSec }
    }

    /**
     * Aggregates strictly closed intraday bars (`15m`, `1h`, `4h`) into completed 00:00 UTC daily bars.
     * Drops any partial/forming UTC day whose close exceeds [nowCloseSec] or lacks full bar coverage.
     */
    fun aggregateToCompletedUtcDaily(
        bars: List<Candle>,
        sourceInterval: String,
        nowCloseSec: Long = System.currentTimeMillis() / 1000L
    ): List<Candle> {
        val normSrc = sourceInterval.trim().lowercase(Locale.US)
        if (normSrc == "1d") return sliceClosedAt(bars, "1d", nowCloseSec)
        return aggregateToCompletedUtcHigherTf(
            bars = bars,
            sourceInterval = normSrc,
            targetInterval = "1d",
            nowCloseSec = nowCloseSec
        )
    }

    /**
     * Aggregates strictly closed lower-timeframe bars into completed higher-timeframe UTC buckets
     * (e.g. `15m/1h/4h -> 1d`, `1d/4h -> 1w`, `15m/1h -> 4h`).
     */
    fun aggregateToCompletedUtcHigherTf(
        bars: List<Candle>,
        sourceInterval: String,
        targetInterval: String,
        nowCloseSec: Long = System.currentTimeMillis() / 1000L
    ): List<Candle> {
        if (bars.isEmpty() || nowCloseSec <= 0L) return emptyList()
        val normSrc = sourceInterval.trim().lowercase(Locale.US)
        val normDst = targetInterval.trim().lowercase(Locale.US)
        val srcSec = CandleDataAuditor.intervalToSeconds(normSrc)
        val dstSec = CandleDataAuditor.intervalToSeconds(normDst)

        if (dstSec == srcSec) return sliceClosedAt(bars, normDst, nowCloseSec)
        if (dstSec < srcSec || dstSec % srcSec != 0L) return emptyList()

        val expectedPerBucket = (dstSec / srcSec).toInt().coerceAtLeast(1)
        val closedSrc = sliceClosedAt(bars, normSrc, nowCloseSec)
        if (closedSrc.size < expectedPerBucket) return emptyList()

        val grouped = LinkedHashMap<Long, MutableList<Candle>>()
        for (c in closedSrc) {
            val bucketStart = when (normDst) {
                "1w" -> utcWeekBucketStart(c.timeSec)
                "1d" -> utcDayBucketStart(c.timeSec)
                else -> Math.floorDiv(c.timeSec, dstSec) * dstSec
            }
            grouped.getOrPut(bucketStart) { ArrayList(expectedPerBucket) }.add(c)
        }

        val out = ArrayList<Candle>(grouped.size)
        for ((bucketStart, group) in grouped.entries.sortedBy { it.key }) {
            if ((bucketStart + dstSec) > nowCloseSec) continue
            if (group.size < expectedPerBucket) continue

            val sortedGroup = group.sortedBy { it.timeSec }
            val anyBadVol = sortedGroup.any { !it.volume.isFinite() || it.volume < 0.0 }
            val aggVol = if (anyBadVol) Double.NaN else sortedGroup.sumOf { it.volume }
            out.add(
                Candle(
                    timeSec = bucketStart,
                    open = sortedGroup.first().open,
                    high = sortedGroup.maxOf { it.high },
                    low = sortedGroup.minOf { it.low },
                    close = sortedGroup.last().close,
                    volume = aggVol
                )
            )
        }
        return out
    }

    /**
     * Builds an exact UTC timestamp-keyed map of N-bar percentage returns (e.g. BTC 20-bar return).
     * Missing timestamps stay absent — callers never pair misaligned tail indices.
     */
    fun buildAlignedReturnMap(
        bars: List<Candle>?,
        lookback: Int = 20
    ): Map<Long, Double> {
        if (bars.isNullOrEmpty() || lookback <= 0) return emptyMap()
        val clean = bars
            .filter { CandleDataAuditor.isValidOhlc(it) }
            .distinctBy { it.timeSec }
            .sortedBy { it.timeSec }
        if (clean.size <= lookback) return emptyMap()

        val out = HashMap<Long, Double>(clean.size)
        for (i in lookback until clean.size) {
            val prevClose = clean[i - lookback].close
            val curClose = clean[i].close
            if (prevClose > 0.0) {
                val ret = (curClose - prevClose) / prevClose
                if (ret.isFinite()) out[clean[i].timeSec] = ret
            }
        }
        return out
    }

    /**
     * Pairs two candle series strictly on identical UTC `timeSec` timestamps (sorted ascending).
     */
    fun alignSeriesByTimestamp(
        primary: List<Candle>,
        reference: List<Candle>?
    ): List<Pair<Candle, Candle>> {
        if (primary.isEmpty() || reference.isNullOrEmpty()) return emptyList()
        val refMap = HashMap<Long, Candle>(reference.size)
        for (r in reference) {
            if (CandleDataAuditor.isValidOhlc(r)) refMap[r.timeSec] = r
        }
        val pairs = ArrayList<Pair<Candle, Candle>>(primary.size)
        for (p in primary) {
            if (!CandleDataAuditor.isValidOhlc(p)) continue
            refMap[p.timeSec]?.let { r -> pairs.add(p to r) }
        }
        return pairs.sortedBy { it.first.timeSec }
    }
}

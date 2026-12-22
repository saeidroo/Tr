package com.stormsignal.app.domain.engine

import com.stormsignal.app.domain.model.Candle
import com.stormsignal.app.domain.model.MarketTicker
import com.stormsignal.app.domain.model.MarketTrendPulse
import com.stormsignal.app.domain.model.SignalDirection
import kotlin.math.tanh

/**
 * Global Crypto Market Trend & Breadth Pulse Engine.
 *
 * Computes real-time market-wide health directly from active USDT exchange tickers + BTC trend:
 * - Market Breadth (Advancers vs Decliners %)
 * - Median 24h return (outlier-resistant)
 * - Altcoin Rotation / Outperformance vs BTC (Altseason pulse)
 * - BTC macro position vs EMA50/200
 * - Unified Market Trend Score (0..100) + Persian tactical guidance
 */
object MarketTrendEngine {

    fun compute(
        allTickers: List<MarketTicker>,
        btcBars: List<Candle>? = null
    ): MarketTrendPulse {
        val active = allTickers.filter { t ->
            t.symbol.endsWith("USDT") &&
                t.symbol !in StormRadarEngine.STABLE_OR_PEGGED &&
                !StormRegistries.isLeveragedSymbol(t.symbol) &&
                !StormRegistries.isLeveragedBase(t.baseAsset) &&
                t.price > 0.0 &&
                t.quoteVolume24h >= 300_000.0
        }
        if (active.isEmpty()) {
            return MarketTrendPulse(
                score0To100 = 50.0,
                regimeLabelFa = "در انتظار داده کل بازار",
                direction = SignalDirection.NEUTRAL,
                advancingPct = 50.0,
                decliningPct = 50.0,
                medianChange24hPct = 0.0,
                altOutperformPct = 50.0,
                btcChange24hPct = 0.0,
                btcTrendPct = 0.0,
                strongMoversUp = 0,
                strongMoversDown = 0,
                totalCoinsEvaluated = 0,
                summaryFa = "پس از دریافت تیکرهای زنده صرافی‌ها، روند کل بازار محاسبه می‌شود."
            )
        }

        val n = active.size
        val advancers = active.count { it.change24hPct > 0.25 }
        val decliners = active.count { it.change24hPct < -0.25 }
        val advancingPct = (advancers.toDouble() / n) * 100.0
        val decliningPct = (decliners.toDouble() / n) * 100.0

        val sortedChanges = active.map { it.change24hPct }.sorted()
        val medianChange = if (n % 2 == 1) {
            sortedChanges[n / 2]
        } else {
            (sortedChanges[n / 2 - 1] + sortedChanges[n / 2]) * 0.5
        }

        val btcTicker = active.firstOrNull { it.symbol == "BTCUSDT" }
        val btcChg24 = btcTicker?.change24hPct ?: 0.0

        val alts = active.filter { it.symbol !in StormRadarEngine.MAJOR_COINS }
        val altOutperformPct = if (alts.isNotEmpty()) {
            (alts.count { it.change24hPct > btcChg24 + 0.3 }.toDouble() / alts.size) * 100.0
        } else 50.0

        val strongUp = active.count { it.change24hPct >= 5.0 }
        val strongDown = active.count { it.change24hPct <= -5.0 }
        val thrustRatio = ((strongUp - strongDown).toDouble() / maxOf(1, strongUp + strongDown))

        val btcTrendPct = if (btcBars != null && btcBars.size >= 50) {
            val closes = btcBars.map { it.close }
            val ema50 = IndicatorMath.ema(closes, 50).last().coerceAtLeast(1e-9)
            ((closes.last() - ema50) / ema50) * 100.0
        } else {
            btcChg24 * 0.65
        }

        // Composite Global Market Trend Score (0..100, centered strictly at 50.0)
        val breadthComp = ((advancingPct - 50.0) / 50.0) // -1..+1
        val medianComp = tanh(medianChange / 3.8)        // -1..+1
        val btcComp = tanh(btcTrendPct / 4.0)            // -1..+1
        val thrustComp = thrustRatio                     // -1..+1

        val rawSigned = IndicatorMath.clamp(
            breadthComp * 0.38 +
                medianComp * 0.28 +
                btcComp * 0.20 +
                thrustComp * 0.14,
            -1.0,
            1.0
        )
        val score100 = IndicatorMath.clamp(50.0 + rawSigned * 46.0, 4.0, 96.0)

        val direction = when {
            score100 >= 58.0 -> SignalDirection.LONG
            score100 <= 42.0 -> SignalDirection.SHORT
            else -> SignalDirection.NEUTRAL
        }

        val regimeLabelFa = when {
            score100 >= 72.0 -> "صعودی پرقدرت (Risk-On)"
            score100 >= 58.0 -> "صعودی ملایم و سالم"
            score100 <= 28.0 -> "نزولی شدید (Risk-Off)"
            score100 <= 42.0 -> "نزولی محتاط و فروشنده"
            altOutperformPct >= 62.0 -> "رنج BTC · چرخش نقدینگی به آلت‌کوین‌ها"
            else -> "رنج و تعادل بازار"
        }

        val summaryFa = when {
            score100 >= 72.0 ->
                "${advancingPct.toInt()}% بازار سبز است (میانه ${"%+.1f".format(medianChange)}%)؛ فضای مناسب برای شکار شکست‌ها و جرقه اولیه صعودی."
            score100 >= 58.0 ->
                "برتری خریداران در ${advancingPct.toInt()}% ارزها؛ اولویت با پولبک‌های ساختاری و ارزهای دارای قدرت نسبی (RS) مثبت."
            score100 <= 28.0 ->
                "فشار فروش گسترده در ${decliningPct.toInt()}% بازار؛ اولویت با هشدارهای پیش‌دامپ و حفظ سرمایه روی معاملات خرید."
            score100 <= 42.0 ->
                "فضای محتاط و متمایل به نزول (میانه ${"%+.1f".format(medianChange)}%)؛ فقط شکارهای با قدرت نسبی بسیار بالا معتبرند."
            altOutperformPct >= 60.0 ->
                "بیت‌کوین در تعادل است اما ${altOutperformPct.toInt()}% آلت‌کوین‌ها عملکرد بهتر از BTC دارند؛ فصل شکار گزینشی میان‌مارکت‌ها."
            else ->
                "بازار در تعادل است (${advancingPct.toInt()}% سبز)؛ بهترین فرصت‌ها در فشردگی‌های اسکوئیز و بریک‌اوت‌های تاییدشده با حجم است."
        }

        return MarketTrendPulse(
            score0To100 = score100,
            regimeLabelFa = regimeLabelFa,
            direction = direction,
            advancingPct = advancingPct,
            decliningPct = decliningPct,
            medianChange24hPct = medianChange,
            altOutperformPct = altOutperformPct,
            btcChange24hPct = btcChg24,
            btcTrendPct = btcTrendPct,
            strongMoversUp = strongUp,
            strongMoversDown = strongDown,
            totalCoinsEvaluated = n,
            summaryFa = summaryFa
        )
    }
}

package com.example.data.audit

import com.example.domain.model.MarketTrendPulse
import com.example.domain.model.UnifiedAnalysisResult
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import java.util.Locale

sealed interface DeepAuditUiState {
    data object Idle : DeepAuditUiState
    data object Loading : DeepAuditUiState
    data class Streaming(val text: String, val modelUsed: String) : DeepAuditUiState
    data class Success(val text: String, val modelUsed: String) : DeepAuditUiState
    data class Error(val message: String) : DeepAuditUiState
}

/**
 * Deterministic, fully offline audit built only from the app's current analysis.
 * It does not call a cloud model, Firebase, authentication, or external services.
 */
class LocalDeepAuditService {

    fun streamDeepAudit(
        analysis: UnifiedAnalysisResult,
        marketTrend: MarketTrendPulse? = null
    ): Flow<DeepAuditUiState> = flow {
        emit(DeepAuditUiState.Loading)
        emit(
            DeepAuditUiState.Success(
                text = buildAuditReport(analysis, marketTrend),
                modelUsed = "ممیزی محلی Storm Signal"
            )
        )
    }

    private fun buildAuditReport(
        a: UnifiedAnalysisResult,
        marketTrend: MarketTrendPulse?
    ): String {
        fun number(value: Double, decimals: Int = 2): String =
            if (value.isFinite()) String.format(Locale.US, "%.${decimals}f", value) else "ناموجود"

        fun price(value: Double): String =
            if (value.isFinite() && value > 0.0) String.format(Locale.US, "%,.6f", value) else "ناموجود"

        val availableMtf = a.mtfAlignments.filter { it.available }
        val mtfText = if (availableMtf.isEmpty()) "هیچ تایم‌فریم معتبری موجود نیست"
        else availableMtf.joinToString(" | ") { "${it.timeframe}: ${it.direction.labelFa}" }

        val indicatorText = a.technical.indicatorValidity.entries.joinToString(" | ") {
            "${it.key}: ${it.value.name}"
        }.ifBlank { "وضعیت اندیکاتورها ثبت نشده است" }

        val marketText = marketTrend?.let {
            "${it.regimeLabelFa} | ${number(it.score0To100, 0)}/100 | صعودی‌ها ${number(it.advancingPct, 0)}% | نزولی‌ها ${number(it.decliningPct, 0)}%"
        } ?: "داده نبض کل بازار موجود نیست"

        val historicalProbability = if (
            a.historical.isProbabilityCalibrated &&
            a.historical.longProb.isFinite() &&
            a.historical.shortProb.isFinite()
        ) {
            "Long ${number(a.historical.longProb * 100.0, 1)}% / Short ${number(a.historical.shortProb * 100.0, 1)}%"
        } else {
            "غیرقابل گزارش؛ مدل هنوز کالیبراسیون OOS معتبر ندارد"
        }

        val evText = if (
            a.tradePlan.isProbabilityCalibrated &&
            a.tradePlan.evNetPct.isFinite()
        ) {
            "${number(a.tradePlan.evNetPct)}%"
        } else {
            "غیرقابل گزارش؛ کالیبراسیون مستقل Consensus موجود نیست"
        }

        val previousDay = a.genesis.previousDaySummary?.let {
            if (it.available) it.summaryFa else "کندل روز قبل در دسترس نیست"
        } ?: "کندل روز قبل در دسترس نیست"

        return buildString {
            appendLine("ممیزی محلی هشت‌محوره")
            appendLine("این گزارش فقط داده‌ها و خروجی‌های محاسبه‌شده داخل برنامه را خلاصه می‌کند؛ مدل ابری یا پیش‌بینی جدیدی تولید نشده است.")
            appendLine()
            appendLine("۱) اعتبار داده‌ها")
            appendLine("نماد ${a.canonicalSymbol} | تایم‌فریم ${a.interval} | منبع ${a.source}")
            appendLine("DataContract: ${number(a.contract.integrityScore * 100.0, 1)}% | کندل بسته ${a.contract.closedBarsCount} | کندل گمشده ${a.contract.missingBars} | ترتیب زمانی ${a.contract.monotonicOk} | هشدار تازگی ${a.contract.staleDataWarning}")
            appendLine()
            appendLine("۲) توافق سه مغز")
            appendLine("Technical: ${a.technical.direction.labelFa} | امتیاز ${number(a.technical.score0To10, 1)}/10")
            appendLine("Genesis 64: ${a.genesis.direction.labelFa} | امتیاز ${number(a.genesis.directionalScore0To10, 1)}/10 | گیت کیفیت ${number(a.genesis.qualityGateScore0To10, 1)}/10")
            appendLine("Historical: ${a.historical.direction.labelFa} | رژیم ${a.historical.regimeKey} | احتمال‌ها: $historicalProbability")
            appendLine("Consensus: ${a.consensus.verdict.labelFa} | ${a.consensus.summaryFa}")
            appendLine()
            appendLine("۳) تایم‌فریم‌ها و کندل روز قبل")
            appendLine(mtfText)
            appendLine("Previous-Day: $previousDay")
            appendLine()
            appendLine("۴) نبض بازار")
            appendLine(marketText)
            appendLine()
            appendLine("۵) کیفیت اندیکاتورها و داده‌های ناقص")
            appendLine(indicatorText)
            appendLine("وتوها: ${a.consensus.vetoReasonsFa.joinToString("؛ ").ifBlank { "موردی ثبت نشده" }}")
            appendLine("ریسک‌های Genesis: ${a.genesis.riskVetoReasonsFa.joinToString("؛ ").ifBlank { "موردی ثبت نشده" }}")
            appendLine()
            appendLine("۶) کیفیت ورود")
            appendLine("Entry ${price(a.tradePlan.entry)} | SL ${price(a.tradePlan.sl)} | ATR ${number(a.technical.atrPct)}%")
            appendLine("وضعیت کالیبراسیون احتمال برد: ${if (a.tradePlan.isProbabilityCalibrated) "کالیبره" else "تأییدنشده"}")
            appendLine()
            appendLine("۷) ابطال سناریو")
            appendLine(a.tradePlan.invalidationFa)
            appendLine()
            appendLine("۸) مدیریت ریسک")
            appendLine("TP1 ${price(a.tradePlan.tp1)} | TP2 ${price(a.tradePlan.tp2)} | TP3 ${price(a.tradePlan.tp3)}")
            appendLine("R:R اول ${number(a.tradePlan.rr1)} | EV خالص: $evText")
            appendLine()
            appendLine("محدودیت: این ممیزی مستقل از سرویس ابری است و جایگزین کالیبراسیون آماری، بک‌تست معتبر یا تصمیم‌گیری انسانی نیست.")
        }.trim()
    }
}

package com.stormsignal.app.data.ai

import com.stormsignal.app.domain.model.MarketTrendPulse
import com.stormsignal.app.domain.model.SignalVerdict
import com.stormsignal.app.domain.model.UnifiedAnalysisResult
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
 * Deterministic, fully offline local audit service replacing Firebase AI / Gemini.
 * Zero network calls, zero cloud dependencies, strictly preserves consensus WAIT verdicts and rejectionCodes.
 */
class LocalDeterministicAuditService {

    data class AuditValidationResult(
        val isValid: Boolean,
        val reasonFa: String = ""
    )

    companion object {
        const val ENGINE_LABEL = "ممیزی محلی قطعی (آفلاین — بدون AI)"

        fun validateAuditOutput(text: String, analysis: UnifiedAnalysisResult): AuditValidationResult {
            val trimmed = text.trim()
            if (trimmed.isEmpty()) {
                return AuditValidationResult(false, "گزارش ممیزی خالی است.")
            }
            val upper = trimmed.uppercase(Locale.US)
            if (analysis.consensus.verdict == SignalVerdict.WAIT) {
                val attemptsOverride =
                    (upper.contains("تغییر دهید") || upper.contains("OVERRIDE")) &&
                        (upper.contains("STRONG_BUY") || upper.contains("STRONG_SELL"))
                if (attemptsOverride) {
                    return AuditValidationResult(
                        false,
                        "گزارش ممیزی اجازه تغییر تصمیم نهایی WAIT را ندارد."
                    )
                }
            }
            val missingCode = analysis.consensus.rejectionCodes.firstOrNull { code ->
                upper.contains("نادیده بگیرید") && upper.contains(code.uppercase(Locale.US))
            }
            if (missingCode != null) {
                return AuditValidationResult(
                    false,
                    "گزارش ممیزی نباید کد رد $missingCode را نادیده بگیرد."
                )
            }
            return AuditValidationResult(true)
        }
    }

    fun buildAuditReportText(
        analysis: UnifiedAnalysisResult,
        marketTrend: MarketTrendPulse? = null
    ): String = buildString {
        val c = analysis.consensus
        val tech = analysis.technical
        val gen = analysis.genesis
        val hist = analysis.historical
        val plan = analysis.tradePlan
        val contract = analysis.contract

        appendLine("گزارش ممیزی محلی قطعی — ${analysis.canonicalSymbol} (${analysis.interval})")
        appendLine("منبع داده: ${analysis.source} | کندل‌های بسته معتبر: ${contract.closedBarsCount} | کیفیت داده: ${"%.0f%%".format(Locale.US, contract.integrityScore * 100.0)}")
        appendLine()

        appendLine("۱. وضعیت نهایی اجماع سه‌مغز")
        appendLine("• رأی رسمی: ${c.verdict.labelFa} | وضعیت اجماع: ${c.consensusStatus.labelFa}")
        appendLine("• امتیاز ترکیبی: ${if (c.unifiedScore0To100.isFinite()) "%.1f/100".format(Locale.US, c.unifiedScore0To100) else "ناموجود"} | درجه: ${c.signalGrade}")
        appendLine("• وزن‌های فعال: ${c.weightRationaleFa.ifBlank { "Tech=${"%.0f%%".format(c.technicalWeight * 100)} / Gen=${"%.0f%%".format(c.genesisWeight * 100)} / Hist=${"%.0f%%".format(c.historicalWeight * 100)}" }}")
        appendLine()

        appendLine("۲. کیفیت داده هر مغز")
        appendLine("• تکنیکال: امتیاز ${"%.1f".format(Locale.US, tech.score0To10)}/10 | کیفیت ${if (c.technicalQualityScore.isFinite()) "%.1f/10".format(Locale.US, c.technicalQualityScore) else "ناموجود"} | EMA200=${if (tech.ema200Valid) "معتبر" else "ناموجود"}")
        appendLine("• جنسیس ۶۴: جهت ${"%.1f".format(Locale.US, gen.directionalScore0To10)}/10 | گیت کیفیت ${"%.1f".format(Locale.US, gen.qualityGateScore0To10)}/10 | دروس در دسترس: ${gen.availableLessonCount}/${gen.registryCount}")
        appendLine("• تاریخی (${hist.timeframe.ifBlank { analysis.interval }}): وضعیت ${hist.validationStatus} | مشارکت در اجماع: ${if (hist.isParticipatingInConsensus) "بله" else "خیر (بدون رأی)"}")
        appendLine("  - EMA200 تاریخی: ${if (hist.ema200Available) "معتبر (دوره ${hist.actualEmaPeriodUsed})" else "ناموجود (${hist.validCandlesCount} < 200 کندل معتبر)"}")
        appendLine("  - تطبیق زمانی BTC: ${if (hist.btcAligned) "تطبیق دقیق UTC" else "ناموجود (بدون جایگزینی صفر)"}")
        appendLine()

        appendLine("۳. تایم‌فریم‌های چندگانه (MTF) و رژیم بازار")
        appendLine("• رژیم: ${c.marketRegimeFa.ifBlank { "نامشخص" }}")
        appendLine("• تایم‌فریم‌های معتبر: ${c.mtfAvailableCount} | نسبت هم‌سویی: ${if (c.mtfAgreementRatio.isFinite()) "%.0f%%".format(Locale.US, c.mtfAgreementRatio * 100.0) else "ناموجود"}")
        marketTrend?.let {
            appendLine("• نبض کل بازار: ${it.regimeLabelFa} (${"%.0f".format(Locale.US, it.score0To100)}/100)")
        }
        appendLine()

        appendLine("۴. کندل تکمیل‌شده روز قبل و وضعیت اخبار")
        val prevDay = gen.previousDaySummary
        if (prevDay != null && prevDay.available) {
            appendLine("• کندل روز قبل: ${prevDay.direction.labelFa} | امتیاز ${"%.1f".format(Locale.US, prevDay.score0To10)}/10 | ${prevDay.multiDaySequenceFa}")
        } else {
            appendLine("• کندل تکمیل‌شده روز قبل: ناموجود")
        }
        val newsSource = analysis.news.source.ifBlank { "NONE" }
        if (analysis.news.items.isEmpty() || newsSource.equals("NONE", ignoreCase = true)) {
            appendLine("• اخبار و احساسات: ناموجود (بدون جایگزینی خنثی یا ساختگی)")
        } else {
            appendLine("• اخبار (${newsSource}): ${analysis.news.items.size} مورد | ترس و طمع: ${analysis.news.fearGreedIndex} (${analysis.news.fearGreedLabelFa})")
        }
        appendLine()

        appendLine("۵. وتوها و کدهای رد فعال (غیرقابل چشم‌پوشی)")
        if (c.rejectionCodes.isEmpty() && c.vetoReasonsFa.isEmpty()) {
            appendLine("• هیچ وتوی فعالی ثبت نشده است.")
        } else {
            if (c.rejectionCodes.isNotEmpty()) {
                appendLine("• کدهای رد: ${c.rejectionCodes.joinToString(", ")}")
            }
            c.vetoReasonsFa.take(8).forEach { v ->
                appendLine("• $v")
            }
        }
        appendLine()

        appendLine("۶. برنامه مدیریت ریسک (فقط تحلیلی — بدون معامله خودکار)")
        if (c.verdict == SignalVerdict.WAIT) {
            appendLine("• تصمیم قطعی: WAIT — ورود جدید مجاز نیست.")
        } else {
            appendLine("• سمت: ${plan.side.labelFa} | R:R هدف ۱: ${"%.2f".format(Locale.US, plan.rr1)} | EV تخمینی (غیرکالیبره): ${"%+.2f%%".format(Locale.US, plan.evNetPct)}")
            appendLine("• ابطال ساختار: ${plan.invalidationFa}")
        }
        appendLine("• وضعیت کالیبراسیون: ${c.calibrationStatusFa}")
    }.trim()

    fun runLocalAudit(
        analysis: UnifiedAnalysisResult,
        marketTrend: MarketTrendPulse? = null
    ): DeepAuditUiState {
        val text = buildAuditReportText(analysis, marketTrend)
        val validation = validateAuditOutput(text, analysis)
        return if (validation.isValid) {
            DeepAuditUiState.Success(text = text, modelUsed = ENGINE_LABEL)
        } else {
            DeepAuditUiState.Error(validation.reasonFa)
        }
    }

    fun streamDeepAudit(
        analysis: UnifiedAnalysisResult,
        marketTrend: MarketTrendPulse? = null
    ): Flow<DeepAuditUiState> = flow {
        emit(DeepAuditUiState.Loading)
        emit(runLocalAudit(analysis, marketTrend))
    }
}

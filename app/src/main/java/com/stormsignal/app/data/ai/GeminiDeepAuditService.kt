package com.stormsignal.app.data.ai

import android.util.Log
import com.stormsignal.app.domain.engine.TechnicalBrainEngine
import com.stormsignal.app.domain.model.MarketTrendPulse
import com.stormsignal.app.domain.model.UnifiedAnalysisResult
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withTimeout
import java.io.IOException
import java.net.UnknownHostException

private const val TAG = "GeminiDeepAudit"
private const val DEFAULT_PRIMARY_TIMEOUT_MS = 25_000L
private const val DEFAULT_FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded"
)

sealed interface DeepAuditUiState {
    data object Idle : DeepAuditUiState
    data object Loading : DeepAuditUiState
    data class Streaming(val text: String, val modelUsed: String) : DeepAuditUiState
    data class Success(val text: String, val modelUsed: String) : DeepAuditUiState
    data class Error(val message: String) : DeepAuditUiState
}

/**
 * Gemini Deep Institutional Signal Auditor powered by Firebase AI Logic (no API key).
 * Uses gemini-4-hydrogen with configurable ThinkingLevel (default LOW, 25s budget)
 * paired with automatic failover to gemini-3.5-flash-lite (default MINIMAL, 35s budget).
 */
class GeminiDeepAuditService(
    private val primaryTimeoutMs: Long = DEFAULT_PRIMARY_TIMEOUT_MS,
    private val fallbackTimeoutMs: Long = DEFAULT_FALLBACK_TIMEOUT_MS,
    private val primaryThinkingLevel: ThinkingLevel = ThinkingLevel.LOW,
    private val fallbackThinkingLevel: ThinkingLevel = ThinkingLevel.MINIMAL
) {

    companion object {
        internal fun classifyErrorFa(e: Throwable): String {
            if (e is TimeoutCancellationException || e is RequestTimeoutException) {
                return "زمان پاسخگویی سرویس هوش مصنوعی به پایان رسید (Timeout). لطفاً اتصال شبکه را بررسی کرده و دوباره تلاش کنید."
            }
            if (e is QuotaExceededException) {
                return "سهمیه موقت سرویس Gemini پر شده است (HTTP 429). لطفاً چند لحظه دیگر مجدداً تلاش کنید."
            }
            if (e is UnknownHostException || e is IOException) {
                return "خطای شبکه: دسترسی به سرور Firebase / Gemini برقرار نشد. اینترنت خود را بررسی کنید."
            }
            val msg = e.message.orEmpty().lowercase()
            return when {
                "firebaseapp" in msg || "not initialized" in msg || "api key" in msg && "firebase" in msg ->
                    "پیکربندی Firebase یا App ID در پروژه کامل نیست. وضعیت Firebase و Google Services را بررسی کنید."
                "app check" in msg || "403" in msg ->
                    "خطای احراز اصالت App Check (HTTP 403): توکن امنیتی دستگاه توسط سرور تایید نشد."
                "404" in msg || "not found" in msg && "model" in msg ->
                    "مدل هوش مصنوعی انتخاب‌شده در این منطقه یا نسخه در دسترس نیست (HTTP 404)."
                "429" in msg || "quota" in msg || "resource_exhausted" in msg ->
                    "محدودیت نرخ درخواست یا سهمیه Gemini فعال شد (HTTP 429). کمی صبر کرده و دوباره امتحان کنید."
                else -> e.localizedMessage?.takeIf { it.isNotBlank() }
                    ?: "خطای غیرمنتظره در ممیزی هوش مصنوعی."
            }
        }
    }

    private val systemPrompt = content {
        text(
            """
            شما یک تحلیل‌گر ارشد کمی و مدیر ریسک نهادی (Institutional Quant Risk Auditor) هستید.
            وظیفه شما ممیزی عمیق و بی‌طرفانه سیگنال سه‌مغز (Technical 16-Engine + Storm Genesis 64 + Historical Brain) است.
            قوانین سخت‌گیرانه:
            1. به زبان فارسی روان، دقیق، حرفه‌ای و ساختاریافته پاسخ دهید.
            2. هرگز توصیه به معامله خودکار یا اتوپایلوت نکنید (برنامه صرفاً تحلیلی است) و وعده سود قطعی ندهید.
            3. اگر هر داده‌ای «ناموجود» یا غیرکالیبره است، صریحاً به آن اشاره کنید و هرگز عدد یا واقعیت جدیدی نسازید.
            4. خروجی را دقیقاً در ۸ محور کوتاه و شفاف سازمان‌دهی کنید:
               1) اعتبار داده‌ها و وضعیت کندل‌های بسته (Data Contract)
               2) جمع‌بندی و توافق یا واگرایی سه‌مغز
               3) تضاد تایم‌فریم‌ها و کندل روز قبل (Previous-Day Intelligence)
               4) رژیم بازار و نبض کلی (Regime & Breadth)
               5) ریسک‌های پنهان، نوسان غیرعادی و تله نقدینگی
               6) کیفیت ورود و دیرهنگام بودن یا نبودن (Entry Timing & Calibration Status)
               7) شرایط ابطال دقیق سناریو (Invalidation)
               8) برنامه مدیریت ریسک، R:R و ارزش انتظاری
            """.trimIndent()
        )
    }

    private val primaryModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            systemInstruction = systemPrompt,
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = primaryThinkingLevel
                }
            }
        )
    }

    private val fallbackModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            systemInstruction = systemPrompt,
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = fallbackThinkingLevel
                }
            }
        )
    }

    private fun isTransientFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val msg = e.message.orEmpty().lowercase()
            if ("app check" in msg || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(msg)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(msg) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { it in msg }
        }
        return false
    }

    fun streamDeepAudit(
        analysis: UnifiedAnalysisResult,
        marketTrend: MarketTrendPulse? = null
    ): Flow<DeepAuditUiState> = flow {
        emit(DeepAuditUiState.Loading)
        if (runCatching { FirebaseApp.getInstance() }.isFailure) {
            emit(DeepAuditUiState.Error("Firebase در این بیلد مقداردهی اولیه نشده است؛ ممیزی هوش مصنوعی در دسترس نیست."))
            return@flow
        }
        val prompt = buildAuditPrompt(analysis, marketTrend)

        try {
            val text = streamFromModel(
                primaryModel,
                "gemini-4-hydrogen (Low Thinking)",
                primaryTimeoutMs,
                prompt
            ) { partial ->
                emit(DeepAuditUiState.Streaming(partial, "gemini-4-hydrogen (Low Thinking)"))
            }
            if (text.isNotBlank()) {
                emit(DeepAuditUiState.Success(text, "gemini-4-hydrogen (Low Thinking)"))
            } else {
                emit(DeepAuditUiState.Error("مدل پاسخی برنگرداند. لطفاً دوباره تلاش کنید."))
            }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out; falling back to gemini-3.5-flash-lite", e)
            runFallback(prompt) { emit(it) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (isTransientFailure(e)) {
                Log.w(TAG, "Primary model hit transient error; falling back", e)
                runFallback(prompt) { emit(it) }
            } else {
                Log.e(TAG, "Gemini Deep Audit failed", e)
                emit(DeepAuditUiState.Error(classifyErrorFa(e)))
            }
        }
    }

    private suspend fun runFallback(
        prompt: String,
        emitter: suspend (DeepAuditUiState) -> Unit
    ) {
        try {
            emitter(DeepAuditUiState.Loading)
            val text = streamFromModel(
                fallbackModel,
                "gemini-3.5-flash-lite (Failover)",
                fallbackTimeoutMs,
                prompt
            ) { partial ->
                emitter(DeepAuditUiState.Streaming(partial, "gemini-3.5-flash-lite (Failover)"))
            }
            if (text.isNotBlank()) {
                emitter(DeepAuditUiState.Success(text, "gemini-3.5-flash-lite (Failover)"))
            } else {
                emitter(DeepAuditUiState.Error("مدل پشتیبان پاسخی برنگرداند."))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Fallback Gemini call failed", e)
            emitter(DeepAuditUiState.Error(classifyErrorFa(e)))
        }
    }

    private suspend fun streamFromModel(
        model: GenerativeModel,
        label: String,
        timeoutMs: Long,
        prompt: String,
        onPartial: suspend (String) -> Unit
    ): String = withTimeout(timeoutMs) {
        val sb = StringBuilder()
        model.generateContentStream(prompt).collect { chunk ->
            val delta = chunk.text
            if (!delta.isNullOrEmpty()) {
                sb.append(delta)
                onPartial(sb.toString())
            }
        }
        Log.d(TAG, "Completed audit via $label (${sb.length} chars)")
        sb.toString()
    }

    internal fun buildAuditPrompt(
        a: UnifiedAnalysisResult,
        marketTrend: MarketTrendPulse? = null
    ): String {
        val pFmt = { p: Double -> TechnicalBrainEngine.formatSmartPrice(p) }
        val mtfSummary = if (a.mtfAlignments.isEmpty()) "ناموجود" else a.mtfAlignments.joinToString(" | ") {
            "${it.timeframe}: ${it.direction.name} (RSI=${"%.1f".format(it.rsi)}, ADX=${"%.1f".format(it.adx)}, موجود=${it.available})"
        }
        val pillarsSummary = if (a.technical.pillarScores.isNotEmpty()) {
            a.technical.pillarScores.entries.joinToString(" | ") { (k, v) -> "$k=${"%.1f".format(v)}/10" }
        } else "ناموجود"
        val marketTrendSummary = marketTrend?.takeIf { it.totalCoinsEvaluated > 0 }?.let { mt ->
            "${mt.regimeLabelFa} (${"%.0f".format(mt.score0To100)}/100 | سبز ${mt.advancingPct.toInt()}% | میانه ۲۴h ${"%+.1f".format(mt.medianChange24hPct)}% | برتری آلت ${mt.altOutperformPct.toInt()}%)"
        } ?: "ناموجود"
        val vetoes = if (a.consensus.vetoReasonsFa.isEmpty()) "بدون وتو"
        else a.consensus.vetoReasonsFa.joinToString(" ; ")
        val topNews = a.news.items.take(3).joinToString(" | ") { it.title }.ifBlank { "ناموجود" }
        val ichi = a.technical.ichimoku
        val pa = a.technical.priceAction
        val forecastSummary = a.forecast?.let { f ->
            "درجه ${f.forecastGrade} | صعود=${f.bullProbPct}% رنج=${f.sidewaysProbPct}% نزول=${f.bearProbPct}% | انرژی شکست=${f.breakoutEnergyPct}% | ریسک برگشت=${f.reversalRiskPct}% | مگنت بالا=${pFmt(f.upperMagnetPrice)} (${f.upperMagnetLabelFa}) | مگنت پایین=${pFmt(f.lowerMagnetPrice)} (${f.lowerMagnetLabelFa})"
        } ?: "ناموجود"
        val prevDay = a.genesis.previousDaySummary?.let { pd ->
            if (!pd.available) "ناموجود"
            else "جهت=${pd.direction.name} | بدنه/رنج=${"%.2f".format(pd.bodyToRangeRatio)} | فتیله بالا=${"%.2f".format(pd.upperWickRatio)} پایین=${"%.2f".format(pd.lowerWickRatio)} | حجم=${"%.2f".format(pd.volumeExpansionRatio)}x | تضاد درون‌روزی=${pd.intradayConflict} | ${pd.summaryFa}"
        } ?: "ناموجود"
        val spreadNote = a.contract.crossExchangeSpreadPct?.let { "${"%.2f".format(it)}%" } ?: "ناموجود"
        val weeklyNote = a.mtfAlignments.firstOrNull { it.timeframe.equals("1w", ignoreCase = true) }?.let {
            if (it.available) "${it.direction.name} (RSI=${"%.1f".format(it.rsi)}, ADX=${"%.1f".format(it.adx)})" else "ناموجود"
        } ?: "ناموجود"

        return """
            گزارش کمی لحظه‌ای برای ممیزی عمیق ۸ محوره:
            - نماد: ${a.canonicalSymbol} | تایم‌فریم: ${a.interval} | منبع: ${a.source} | قیمت فعلی: ${pFmt(a.price)} (${"%+.2f".format(a.change24hPct)}% در ۲۴h)
            - کیفیت و سلامت داده (Data Contract): امتیاز ${(a.contract.integrityScore * 100).toInt()}% | کندل بسته: ${a.contract.closedBarsCount} | کندل باز حذف‌شده: ${a.contract.droppedFormingBar} | کندل گمشده: ${a.contract.missingBars} | اختلاف بین‌صرافی: $spreadNote | هشدار کهنگی: ${a.contract.staleDataWarning}
            - اجماع نهایی سه‌مغز: ${a.consensus.verdict.labelFa} | امتیاز ${"%.1f".format(a.consensus.unifiedScore0To100)}/100 | اطمینان ${"%.1f".format(a.consensus.confidence0To100)}% | درجه ${a.consensus.signalGrade} | وضعیت کالیبراسیون احتمال: ${a.consensus.calibrationStatusFa}
            - نبض و رژیم کل بازار: $marketTrendSummary | رژیم نماد: ${a.consensus.marketRegimeFa}
            - وتوها و کدهای رد: $vetoes (${a.consensus.rejectionCodes.joinToString(",").ifBlank { "NONE" }})
            - مغز ۱ (تکنیکال ۱۶ موتوره): جهت ${a.technical.direction.name} | امتیاز ${"%.1f".format(a.technical.score0To10)}/10 | ۵ ستون ($pillarsSummary) | ساختار=${a.technical.bosChochFa} | وایکوف=${a.technical.wyckoffPhaseFa} | RSI=${"%.1f".format(a.technical.rsi14)} | ADX=${"%.1f".format(a.technical.adx14)} | ATR%=${"%.2f".format(a.technical.atrPct)}% | RVOL=${"%.2f".format(a.technical.rvol)}x
            - ایچیموکو و پرایس‌اکشن: ${ichi.summaryFa} | ${pa.summaryFa} | S/R Flip=${pa.srFlipZoneFa} | CHOP=${"%.1f".format(pa.choppinessIndex)} ER=${"%.2f".format(pa.efficiencyRatio)}
            - مغز ۲ (جنسیس ۶۴ درس): جهت ${a.genesis.direction.name} | امتیاز جهت‌دار ${"%.1f".format(a.genesis.directionalScore0To10)}/10 | گیت کیفیت ${"%.1f".format(a.genesis.qualityGateScore0To10)}/10 | گیت ریسک ${"%.1f".format(a.genesis.riskScore0To10)}/10 | کندل تکمیل‌شده روز قبل: $prevDay
            - مغز ۳ (حافظه تاریخی): جهت ${a.historical.direction.name} | شانس لانگ ${(a.historical.longProb * 100).toInt()}% | شورت ${(a.historical.shortProb * 100).toInt()}% | کالیبره‌شده OOS: ${a.historical.isProbabilityCalibrated} | ${a.historical.regimeSummaryFa} | محرک‌ها: ${a.historical.topDriversFa.joinToString(", ")}
            - پیش‌بینی کربن: $forecastSummary
            - تایم‌فریم‌های واقعی (MTF): $mtfSummary | ساختار هفتگی (1w): $weeklyNote
            - طرح معاملاتی ساختاری: سمت=${a.tradePlan.side.name} | ورود=${pFmt(a.tradePlan.entry)} | SL=${pFmt(a.tradePlan.sl)} (-${"%.2f".format(a.tradePlan.slDistPct)}%) | TP1=${pFmt(a.tradePlan.tp1)} (R:R=${"%.2f".format(a.tradePlan.rr1)}) | TP2=${pFmt(a.tradePlan.tp2)} | EV=${"%+.2f".format(a.tradePlan.evNetPct)}% | ابطال: ${a.tradePlan.invalidationFa}
            - بک‌تست Walk-Forward روی نمودار: ${a.backtest.totalTrades} معامله | وین‌ریت ${"%.1f".format(a.backtest.winRatePct)}% | PF=${"%.2f".format(a.backtest.profitFactor)} | بازده خالص ${"%+.2f".format(a.backtest.netReturnPct)}% | MaxDD=${"%.1f".format(a.backtest.maxDrawdownPct)}%
            - ترس و طمع: ${a.news.fearGreedIndex} (${a.news.fearGreedLabelFa}) | اخبار اخیر: $topNews
        """.trimIndent()
    }
}

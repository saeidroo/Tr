package com.example.data.ai

import android.util.Log
import com.example.domain.engine.TechnicalBrainEngine
import com.example.domain.model.MarketTrendPulse
import com.example.domain.model.UnifiedAnalysisResult
import com.google.firebase.Firebase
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

private const val TAG = "GeminiDeepAudit"
private const val PRIMARY_TIMEOUT_MS = 45_000L
private const val FALLBACK_TIMEOUT_MS = 25_000L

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
 * Uses gemini-4-hydrogen with ThinkingLevel.HIGH (and NO maxOutputTokens) for complex multi-brain
 * market auditing, paired with automatic transient failover to gemini-3.5-flash-lite.
 */
class GeminiDeepAuditService {

    private val systemPrompt = content {
        text(
            """
            شما یک تحلیل‌گر ارشد کمی و مدیر ریسک نهادی (Institutional Quant Risk Auditor) هستید.
            وظیفه شما ممیزی عمیق و بی‌طرفانه سیگنال سه‌مغز (Technical 16-Engine + Storm Genesis 64 + Historical Brain) است.
            قوانین سخت‌گیرانه:
            1. به زبان فارسی روان، دقیق، حرفه‌ای و ساختاریافته پاسخ دهید.
            2. هرگز توصیه به معامله خودکار یا اتوپایلوت نکنید (برنامه صرفاً تحلیلی است).
            3. اگر تضاد بین تایم‌فریم‌ها، گیت کیفیت جنسیس، یا ریسک خبری وجود دارد، بی‌پرده آن را برجسته کنید و هشدار دهید.
            4. خروجی را در ۴ بخش کوتاه و شفاف بدهید:
               - جمع‌بندی نهادی و اعتبار سیگنال
               - نقاط قوت همگرایی سه‌مغز و تایم‌فریم‌ها
               - ریسک‌های پنهان، تله نقدینگی و سناریوی ابطال
               - برنامه مدیریت ریسک پیشنهادی (بدون وعده سود قطعی)
            """.trimIndent()
        )
    }

    // Primary Deep Thinking model: gemini-4-hydrogen + ThinkingLevel.HIGH + NO maxOutputTokens
    private val primaryModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            systemInstruction = systemPrompt,
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = ThinkingLevel.HIGH
                }
            }
        )
    }

    // Automatic failover for transient timeouts / 429 / 503 overload
    private val fallbackModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            systemInstruction = systemPrompt,
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = ThinkingLevel.MINIMAL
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
        val prompt = buildAuditPrompt(analysis, marketTrend)

        try {
            val text = streamFromModel(primaryModel, "gemini-4-hydrogen (High Thinking)", PRIMARY_TIMEOUT_MS, prompt) { partial ->
                emit(DeepAuditUiState.Streaming(partial, "gemini-4-hydrogen (High Thinking)"))
            }
            if (text.isNotBlank()) {
                emit(DeepAuditUiState.Success(text, "gemini-4-hydrogen (High Thinking)"))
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
                emit(DeepAuditUiState.Error(e.localizedMessage ?: "خطا در اجرای ممیزی هوش مصنوعی."))
            }
        }
    }

    private suspend fun runFallback(
        prompt: String,
        emitter: suspend (DeepAuditUiState) -> Unit
    ) {
        try {
            emitter(DeepAuditUiState.Loading)
            val text = streamFromModel(fallbackModel, "gemini-3.5-flash-lite (Failover)", FALLBACK_TIMEOUT_MS, prompt) { partial ->
                emitter(DeepAuditUiState.Streaming(partial, "gemini-3.5-flash-lite (Failover)"))
            }
            if (text.isNotBlank()) {
                emitter(DeepAuditUiState.Success(text, "gemini-3.5-flash-lite (Failover)"))
            } else {
                emitter(DeepAuditUiState.Error("مدل پشتیبان پاسخی برنگرداند."))
            }
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Fallback model timed out", e)
            emitter(DeepAuditUiState.Error("زمان پاسخگویی هوش مصنوعی به پایان رسید. لطفاً دوباره تلاش کنید."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Fallback Gemini call failed", e)
            emitter(DeepAuditUiState.Error(e.localizedMessage ?: "خطا در اتصال به هوش مصنوعی."))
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

    private fun buildAuditPrompt(
        a: UnifiedAnalysisResult,
        marketTrend: MarketTrendPulse? = null
    ): String {
        val pFmt = { p: Double -> TechnicalBrainEngine.formatSmartPrice(p) }
        val mtfSummary = a.mtfAlignments.joinToString(" | ") {
            "${it.timeframe}: ${it.direction.name} (RSI=${"%.1f".format(it.rsi)}, ADX=${"%.1f".format(it.adx)})"
        }
        val pillarsSummary = if (a.technical.pillarScores.isNotEmpty()) {
            a.technical.pillarScores.entries.joinToString(" | ") { (k, v) -> "$k=${"%.1f".format(v)}/10" }
        } else "ناموجود"
        val marketTrendSummary = marketTrend?.takeIf { it.totalCoinsEvaluated > 0 }?.let { mt ->
            "${mt.regimeLabelFa} (${"%.0f".format(mt.score0To100)}/100 | سبز ${mt.advancingPct.toInt()}% | میانه ۲۴h ${"%+.1f".format(mt.medianChange24hPct)}% | برتری آلت ${mt.altOutperformPct.toInt()}%)"
        } ?: "در دسترس نیست"
        val vetoes = if (a.consensus.vetoReasonsFa.isEmpty()) "بدون وتو"
        else a.consensus.vetoReasonsFa.joinToString(" ; ")
        val topNews = a.news.items.take(3).joinToString(" | ") { it.title }.ifBlank { "بدون خبر مهم" }
        val ichi = a.technical.ichimoku
        val pa = a.technical.priceAction
        val forecastSummary = a.forecast?.let { f ->
            "درجه ${f.forecastGrade} | صعود=${f.bullProbPct}% رنج=${f.sidewaysProbPct}% نزول=${f.bearProbPct}% | انرژی شکست=${f.breakoutEnergyPct}% | ریسک برگشت=${f.reversalRiskPct}% | مگنت بالا=${pFmt(f.upperMagnetPrice)} (${f.upperMagnetLabelFa}) | مگنت پایین=${pFmt(f.lowerMagnetPrice)} (${f.lowerMagnetLabelFa}) | آنالوگ k-NN: ${f.analog.summaryFa}"
        } ?: "در دسترس نیست"

        return """
            گزارش کمی لحظه‌ای برای ممیزی عمیق:
            - نماد: ${a.canonicalSymbol} | تایم‌فریم: ${a.interval} | منبع: ${a.source} | قیمت فعلی: ${pFmt(a.price)} (${"%+.2f".format(a.change24hPct)}% در ۲۴ ساعت)
            - نبض و روند کل بازار کریپتو: $marketTrendSummary
            - کیفیت داده OHLCV: سلامت ${(a.contract.integrityScore * 100).toInt()}% | کندل بسته: ${a.contract.closedBarsCount} | کندل گمشده: ${a.contract.missingBars}
            - اجماع نهایی سه‌مغز: ${a.consensus.verdict.labelFa} | امتیاز ${"%.1f".format(a.consensus.unifiedScore0To100)}/100 | اطمینان ${"%.1f".format(a.consensus.confidence0To100)}% | درجه ${a.consensus.signalGrade}
            - پیش‌بینی استادانه کربن: $forecastSummary
            - وتوها و هشدارهای ریسک: $vetoes
            - مغز ۱ (تکنیکال ۱۶ موتوره): جهت ${a.technical.direction.name} | امتیاز ${"%.1f".format(a.technical.score0To10)}/10 | ۵ ستون ($pillarsSummary) | خرید=${a.technical.bullCount} فروش=${a.technical.bearCount} | ساختار=${a.technical.bosChochFa} | وایکوف=${a.technical.wyckoffPhaseFa} | RSI=${"%.1f".format(a.technical.rsi14)} | ADX=${"%.1f".format(a.technical.adx14)} | ATR%=${"%.2f".format(a.technical.atrPct)}% | RVOL=${"%.2f".format(a.technical.rvol)}x | Squeeze=${a.technical.squeezeOn || a.technical.squeezeRelease}
            - ایچیموکو ۸ فاکتوره (${"%.1f".format(ichi.score0To10)}/10): ${ichi.summaryFa} | ${ichi.kumoTwistFa} | تنکان=${pFmt(ichi.tenkan)} کیجون=${pFmt(ichi.kijun)} (فاصله ${"%+.2f".format(ichi.kijunDistAtr)} ATR)
            - پرایس‌اکشن خالص (${"%.1f".format(pa.score0To10)}/10): ${pa.summaryFa} | S/R Flip=${pa.srFlipZoneFa} | CHOP=${"%.1f".format(pa.choppinessIndex)} ER=${"%.2f".format(pa.efficiencyRatio)} ${if (pa.fakeoutWarningFa.isNotBlank()) "| ${pa.fakeoutWarningFa}" else ""}
            - مغز ۲ (جنسیس ۶۴ درس): جهت ${a.genesis.direction.name} | امتیاز جهت‌دار ${"%.1f".format(a.genesis.directionalScore0To10)}/10 | گیت کیفیت/ریسک ${"%.1f".format(a.genesis.qualityGateScore0To10)}/10 | دامنه‌های صعودی=${a.genesis.bullDomains} نزولی=${a.genesis.bearDomains}
            - مغز ۳ (حافظه تاریخی): جهت ${a.historical.direction.name} | شانس لانگ ${(a.historical.longProb * 100).toInt()}% | شانس شورت ${(a.historical.shortProb * 100).toInt()}% | ${a.historical.regimeSummaryFa} | محرک‌ها: ${a.historical.topDriversFa.joinToString(", ")}
            - تایم‌فریم‌های واقعی (MTF): $mtfSummary
            - طرح ساختاری: سمت=${a.tradePlan.side.name} | ورود=${pFmt(a.tradePlan.entry)} | SL=${pFmt(a.tradePlan.sl)} (-${"%.2f".format(a.tradePlan.slDistPct)}%) | TP1=${pFmt(a.tradePlan.tp1)} (R:R=${"%.2f".format(a.tradePlan.rr1)}) | TP2=${pFmt(a.tradePlan.tp2)} | ارزش انتظاری خالص EV=${"%+.2f".format(a.tradePlan.evNetPct)}%
            - بک‌تست Walk-Forward روی همین نمودار: ${a.backtest.totalTrades} معامله | وین‌ریت ${"%.1f".format(a.backtest.winRatePct)}% | PF=${"%.2f".format(a.backtest.profitFactor)} | بازده خالص ${"%+.2f".format(a.backtest.netReturnPct)}% | MaxDD=${"%.1f".format(a.backtest.maxDrawdownPct)}%
            - ترس و طمع: ${a.news.fearGreedIndex} (${a.news.fearGreedLabelFa}) | اخبار اخیر: $topNews
        """.trimIndent()
    }
}

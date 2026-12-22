package com.stormsignal.app.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.stormsignal.app.domain.engine.TechnicalBrainEngine
import com.stormsignal.app.domain.model.DataQualityStatus
import com.stormsignal.app.domain.model.EntryReadinessStatus
import com.stormsignal.app.domain.model.FullBacktestReport
import com.stormsignal.app.domain.model.MtfDecisionStatus
import com.stormsignal.app.domain.model.MultiTimeframeDecision
import com.stormsignal.app.domain.model.RadarCoverageStats
import com.stormsignal.app.domain.model.TechnicalBrainReport
import com.stormsignal.app.domain.model.TechnicalDirection
import com.stormsignal.app.domain.model.ValidationGateStatus
import com.stormsignal.app.ui.theme.AccentCyan
import com.stormsignal.app.ui.theme.BearCrimson
import com.stormsignal.app.ui.theme.BullEmerald
import com.stormsignal.app.ui.theme.MonoNumberStyle
import com.stormsignal.app.ui.theme.StormBorder
import com.stormsignal.app.ui.theme.StormBorderSubtle
import com.stormsignal.app.ui.theme.StormSurfaceHighest
import com.stormsignal.app.ui.theme.StormTextMuted
import com.stormsignal.app.ui.theme.StormTextPrimary
import com.stormsignal.app.ui.theme.StormTextSecondary
import com.stormsignal.app.ui.theme.StormTheme
import com.stormsignal.app.ui.theme.WarnAmber
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

private fun techDirColor(dir: TechnicalDirection): Color = when (dir) {
    TechnicalDirection.LONG -> BullEmerald
    TechnicalDirection.SHORT -> BearCrimson
    TechnicalDirection.NEUTRAL -> WarnAmber
    TechnicalDirection.INSUFFICIENT_DATA -> StormTextMuted
}

private fun mtfStatusColor(status: MtfDecisionStatus): Color = when (status) {
    MtfDecisionStatus.CONFIRMED -> BullEmerald
    MtfDecisionStatus.EARLY_WATCH -> AccentCyan
    MtfDecisionStatus.WAIT_CONFLICT -> WarnAmber
    MtfDecisionStatus.REJECTED -> BearCrimson
    MtfDecisionStatus.INSUFFICIENT_DATA -> StormTextMuted
}

@Composable
private fun StatusChip(label: String, color: Color) {
    Surface(
        color = color.copy(alpha = 0.14f),
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, color.copy(alpha = 0.35f))
    ) {
        Text(
            text = label,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            style = MaterialTheme.typography.labelSmall,
            color = color,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
fun TechnicalIntelligenceReportCard(report: TechnicalBrainReport) {
    StormCard(
        modifier = Modifier.testTag("tech_intelligence_card"),
        borderColor = StormBorder
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "گزارش مستقل مغز تکنیکال (${report.analysisVersion})",
                        style = MaterialTheme.typography.titleSmall,
                        color = StormTextPrimary,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "رژیم روند: ${report.trendRegime.labelFa} · فاز: ${report.pumpDumpPhase.labelFa}",
                        style = MaterialTheme.typography.bodySmall,
                        color = StormTextSecondary
                    )
                }
                StatusChip(report.direction.labelFa, techDirColor(report.direction))
            }

            // 4 strictly separated metrics
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MetricCell(
                    title = "قدرت روند",
                    value = "${(report.trendStrength0To1 * 100).toInt()}%",
                    color = AccentCyan,
                    modifier = Modifier.weight(1f)
                )
                MetricCell(
                    title = "پوشش داده",
                    value = "${"%.0f".format(report.dataCoveragePct)}%",
                    color = when (report.dataQuality) {
                        DataQualityStatus.HIGH -> BullEmerald
                        DataQualityStatus.MODERATE -> WarnAmber
                        else -> BearCrimson
                    },
                    modifier = Modifier.weight(1f)
                )
                MetricCell(
                    title = "امتیاز مستقل",
                    value = report.score0To10?.let { "${"%.1f".format(it)}/10" } ?: "ناکافی",
                    color = techDirColor(report.direction),
                    modifier = Modifier.weight(1f)
                )
                MetricCell(
                    title = "آمادگی ورود",
                    value = report.entryPlan.status.name,
                    color = when (report.entryPlan.status) {
                        EntryReadinessStatus.READY -> BullEmerald
                        EntryReadinessStatus.WAITING -> WarnAmber
                        EntryReadinessStatus.INVALIDATED, EntryReadinessStatus.EXPIRED -> BearCrimson
                        EntryReadinessStatus.INSUFFICIENT_DATA -> StormTextMuted
                    },
                    modifier = Modifier.weight(1f)
                )
            }

            if (report.overextensionBlocked) {
                Surface(
                    color = WarnAmber.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, WarnAmber.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "گارد ضدتعقیب فعال: فاز ${report.pumpDumpPhase.labelFa} دارای ریسک اصلاح است؛ از ورود دیرهنگام جلوگیری شد.",
                        style = MaterialTheme.typography.bodySmall,
                        color = WarnAmber,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }

            // 5 Centralized Pillars
            HorizontalDivider(color = StormBorderSubtle)
            Text("۵ ستون مستقل (با وزن واقعی و حذف مقادیر نامعتبر)", style = MaterialTheme.typography.labelLarge, color = StormTextPrimary)
            report.pillars.forEach { p ->
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(
                            text = "${p.nameFa} (وزن ${(p.weight * 100).toInt()}% · پوشش ${"%.0f".format(p.coveragePct)}%)",
                            style = MaterialTheme.typography.labelSmall,
                            color = StormTextSecondary
                        )
                        Text(
                            text = p.score0To10?.let { "${"%.1f".format(it)}/10" } ?: "INSUFFICIENT",
                            style = MonoNumberStyle.copy(fontSize = MaterialTheme.typography.labelSmall.fontSize),
                            color = techDirColor(p.direction)
                        )
                    }
                    LinearProgressIndicator(
                        progress = { ((p.score0To10 ?: 0.0) / 10.0).toFloat().coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth(),
                        color = techDirColor(p.direction),
                        trackColor = StormSurfaceHighest
                    )
                }
            }

            // Entry Intelligence Block
            val ep = report.entryPlan
            HorizontalDivider(color = StormBorderSubtle)
            Text("هوش ورود و ابطال (${ep.method.labelFa})", style = MaterialTheme.typography.labelLarge, color = StormTextPrimary)
            if (ep.entryLow != null && ep.entryHigh != null && ep.stopLoss != null && ep.tp1 != null) {
                Text(
                    text = "محدوده ورود: ${TechnicalBrainEngine.formatSmartPrice(ep.entryLow)} – ${TechnicalBrainEngine.formatSmartPrice(ep.entryHigh)}",
                    style = MonoNumberStyle.copy(fontSize = MaterialTheme.typography.bodySmall.fontSize),
                    color = AccentCyan
                )
                Text(
                    text = "SL: ${TechnicalBrainEngine.formatSmartPrice(ep.stopLoss)} | TP1: ${TechnicalBrainEngine.formatSmartPrice(ep.tp1)} | TP2: ${ep.tp2?.let { TechnicalBrainEngine.formatSmartPrice(it) } ?: "—"} | R:R خالص: ${ep.rr1Net?.let { "%.2f".format(it) } ?: "—"}",
                    style = MonoNumberStyle.copy(fontSize = MaterialTheme.typography.bodySmall.fontSize),
                    color = StormTextPrimary
                )
            }
            Text(text = ep.invalidationFa, style = MaterialTheme.typography.bodySmall, color = StormTextSecondary)

            // Real BTC Alignment
            Surface(
                color = StormSurfaceHighest.copy(alpha = 0.65f),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "BTC (${report.btcAlignment.status}): ${report.btcAlignment.noteFa}",
                    style = MaterialTheme.typography.bodySmall,
                    color = StormTextSecondary,
                    modifier = Modifier.padding(8.dp)
                )
            }

            if (report.warningsFa.isNotEmpty()) {
                report.warningsFa.take(3).forEach { w ->
                    Text(text = "• $w", style = MaterialTheme.typography.labelSmall, color = WarnAmber)
                }
            }
        }
    }
}

@Composable
fun MultiTimeframeMatrixCard(decision: MultiTimeframeDecision) {
    StormCard(
        modifier = Modifier.testTag("mtf_matrix_card"),
        borderColor = mtfStatusColor(decision.status).copy(alpha = 0.45f)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "ماتریس چندتایم‌فریمی (4H کشف ← 1D تایید)",
                        style = MaterialTheme.typography.titleSmall,
                        color = StormTextPrimary,
                        fontWeight = FontWeight.Bold
                    )
                    Text(decision.macroContextFa, style = MaterialTheme.typography.labelSmall, color = StormTextSecondary)
                }
                StatusChip(decision.status.name, mtfStatusColor(decision.status))
            }

            HorizontalDivider(color = StormBorderSubtle)
            listOf("15m", "1h", "4h", "1d", "1w").forEach { tf ->
                val op = decision.opinions[tf] ?: return@forEach
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "${tf.uppercase()} · ${op.role.labelFa}",
                            style = MaterialTheme.typography.labelMedium,
                            color = StormTextPrimary,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "${op.trendRegime.labelFa} · RSI: ${op.rsi14?.let { "%.0f".format(it) } ?: "—"} · ADX: ${op.adx14?.let { "%.0f".format(it) } ?: "—"} · پوشش ${"%.0f".format(op.dataCoveragePct)}%",
                            style = MaterialTheme.typography.labelSmall,
                            color = StormTextMuted
                        )
                    }
                    StatusChip(op.direction.name, techDirColor(op.direction))
                }
            }

            decision.confirmReasonsFa.forEach {
                Text("✓ $it", style = MaterialTheme.typography.labelSmall, color = BullEmerald)
            }
            decision.rejectReasonsFa.forEach {
                Text("✕ $it", style = MaterialTheme.typography.labelSmall, color = BearCrimson)
            }
            decision.conflictsFa.forEach {
                Text("! $it", style = MaterialTheme.typography.labelSmall, color = WarnAmber)
            }
        }
    }
}

private fun formatUtcShortDate(timeSec: Long): String {
    if (timeSec <= 0L) return "—"
    return SimpleDateFormat("yyyy-MM-dd HH:mm'Z'", Locale.US).apply {
        timeZone = TimeZone.getTimeZone("UTC")
    }.format(Date(timeSec * 1000L))
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BacktestValidationCard(
    report: FullBacktestReport,
    isProMode: Boolean = true
) {
    val c = StormTheme.colors
    val context = LocalContext.current
    var expanded by remember(isProMode) { mutableStateOf(isProMode) }
    var copiedHash by remember(report.datasetSha256) { mutableStateOf(false) }

    val isValid = report.validationStatus == ValidationGateStatus.VALIDATED
    val badgeCol = when (report.validationStatus) {
        ValidationGateStatus.VALIDATED -> c.bull
        ValidationGateStatus.INSUFFICIENT_VALIDATION -> c.warn
        ValidationGateStatus.MISSING_DATASET,
        ValidationGateStatus.INVALID_DATASET,
        ValidationGateStatus.DATA_LEAKAGE_DETECTED,
        ValidationGateStatus.PURGE_FAILED,
        ValidationGateStatus.VALIDATION_FAILED -> c.bear
    }
    val statusBg = when (report.validationStatus) {
        ValidationGateStatus.VALIDATED -> c.bullSoft
        ValidationGateStatus.INSUFFICIENT_VALIDATION -> c.warnSoft
        else -> c.bearSoft
    }
    val statusTextCol = when (report.validationStatus) {
        ValidationGateStatus.VALIDATED -> c.bullOnSoft
        ValidationGateStatus.INSUFFICIENT_VALIDATION -> c.warnOnSoft
        else -> c.bearOnSoft
    }

    StormCard(
        modifier = Modifier.testTag("full_backtest_validation_card"),
        borderColor = badgeCol
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "بکتست هم‌موتور ضدبازترسیم (Walk-Forward)",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(8.dp))
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = statusBg,
                    border = BorderStroke(1.dp, badgeCol.copy(alpha = 0.5f)),
                    modifier = Modifier.testTag("backtest_status_badge")
                ) {
                    Text(
                        text = report.validationStatus.name,
                        style = MonoNumberStyle.copy(fontSize = MaterialTheme.typography.labelSmall.fontSize, fontWeight = FontWeight.Bold),
                        color = statusTextCol,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }
            Text(
                text = report.engineScopeFa,
                style = MaterialTheme.typography.labelSmall,
                color = c.infoOnSoft
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MetricCell("معاملات OOS", "${report.oosTrades}", MaterialTheme.colorScheme.onSurface, Modifier.weight(1f))
                val oosPfText = if (report.oosProfitFactor.isFinite()) "%.2f".format(report.oosProfitFactor) else "—"
                val oosPfCol = if (report.oosProfitFactor.isFinite() && report.oosProfitFactor >= 1.5) c.bullOnSoft else c.warnOnSoft
                MetricCell("PF (OOS)", oosPfText, oosPfCol, Modifier.weight(1f))
                MetricCell("برد", "${"%.1f".format(report.winRatePct)}%", c.infoOnSoft, Modifier.weight(1f))
                MetricCell("Max DD", "${"%.1f".format(report.maxDrawdownPct)}%", c.bearOnSoft, Modifier.weight(1f))
            }

            if (!isProMode) {
                OutlinedButton(
                    onClick = { expanded = !expanded },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("backtest_toggle_details_button"),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Icon(
                        if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(if (expanded) "بستن جزئیات ممیزی OOS" else "نمایش جزئیات کامل OOS و SHA-256")
                }
            }

            AnimatedVisibility(visible = isProMode || expanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("backtest_pro_details"),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Independent LONG / SHORT resolved trade counts vs >= 200 gate
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val longOk = report.longResolvedTrades >= 200
                        val shortOk = report.shortResolvedTrades >= 200
                        MetricCell(
                            "LONG OOS (≥200)",
                            "${report.longResolvedTrades}",
                            if (longOk) c.bullOnSoft else c.warnOnSoft,
                            Modifier.weight(1f)
                        )
                        MetricCell(
                            "SHORT OOS (≥200)",
                            "${report.shortResolvedTrades}",
                            if (shortOk) c.bullOnSoft else c.warnOnSoft,
                            Modifier.weight(1f)
                        )
                        MetricCell(
                            "کارمزد/اسلیپیج",
                            "${"%.2f".format(report.feeSlippagePctPerTrade)}%",
                            c.textMuted,
                            Modifier.weight(1f)
                        )
                    }

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val purgeCol = if (report.purgedSplitVerified) c.bullOnSoft else c.bearOnSoft
                        val purgeBg = if (report.purgedSplitVerified) c.bullSoft else c.bearSoft
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = purgeBg,
                            border = BorderStroke(1.dp, purgeCol.copy(alpha = 0.4f))
                        ) {
                            Text(
                                text = if (report.purgedSplitVerified) "Purge تأییدشده (${report.purgeBars} کندل)" else "Purge تأییدنشده",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                                color = purgeCol,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                        if (report.datasetVersion.isNotBlank()) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = c.neutralSoft,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                            ) {
                                Text(
                                    text = "دیتاست: ${report.datasetVersion}",
                                    style = MonoNumberStyle.copy(fontSize = MaterialTheme.typography.labelSmall.fontSize),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }

                    // Dataset SHA-256 fingerprint panel
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            val hashText = if (report.datasetSha256.isNotBlank()) {
                                if (report.datasetSha256.length > 24) {
                                    "${report.datasetSha256.take(16)}…${report.datasetSha256.takeLast(8)}"
                                } else {
                                    report.datasetSha256
                                }
                            } else {
                                "ناموجود"
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (copiedHash) "اثرانگشت SHA-256 کپی شد" else "اثرانگشت دیتاست (SHA-256)",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (copiedHash) c.bullOnSoft else c.textMuted
                                )
                                Text(
                                    text = hashText,
                                    style = MonoNumberStyle.copy(fontSize = MaterialTheme.typography.labelSmall.fontSize),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.testTag("backtest_sha256_text")
                                )
                            }
                            if (report.datasetSha256.isNotBlank()) {
                                IconButton(
                                    onClick = {
                                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                        cm?.setPrimaryClip(ClipData.newPlainText("dataset_sha256", report.datasetSha256))
                                        copiedHash = true
                                    },
                                    modifier = Modifier.testTag("backtest_copy_sha256_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.ContentCopy,
                                        contentDescription = "کپی SHA-256",
                                        tint = c.infoOnSoft,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }

                    Text(
                        text = "فولدها: ${report.walkForwardFolds} · Sharpe: ${"%.2f".format(report.sharpeRatio)} · Sortino: ${"%.2f".format(report.sortinoRatio)} · Avg R: ${"%+.2f".format(report.avgRMultiple)} · MAE/MFE: ${"%.2f".format(report.avgMaePct)}%/${"%.2f".format(report.avgMfePct)}%",
                        style = MonoNumberStyle.copy(fontSize = MaterialTheme.typography.labelSmall.fontSize),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    if (report.folds.isNotEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = "بازه‌های زمانی UTC فولدهای OOS:",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                report.folds.forEachIndexed { idx, fold ->
                                    val purgeLabel = if (fold.purgeVerified) "Purge OK" else "Purge FAIL"
                                    val foldCol = if (fold.purgeVerified) c.textMuted else c.bearOnSoft
                                    Text(
                                        text = "#${idx + 1}: OOS ${formatUtcShortDate(fold.oosStartTimeSec)} → ${formatUtcShortDate(fold.oosEndTimeSec)} · $purgeLabel",
                                        style = MonoNumberStyle.copy(fontSize = MaterialTheme.typography.labelSmall.fontSize),
                                        color = foldCol
                                    )
                                }
                            }
                        }
                    }

                    if (report.missingContextFa.isNotBlank()) {
                        Text(
                            text = "محدودیت بازپخش: ${report.missingContextFa}",
                            style = MaterialTheme.typography.labelSmall,
                            color = c.textMuted
                        )
                    }
                }
            }

            if (!isValid && report.insufficientReasonFa.isNotBlank()) {
                Text(report.insufficientReasonFa, style = MaterialTheme.typography.labelSmall, color = statusTextCol)
            }
        }
    }
}

@Composable
fun RadarCoverageCard(stats: RadarCoverageStats) {
    val timeStr = rememberTimeStr(stats.lastScanTimeMs)
    StormCard(
        modifier = Modifier.testTag("radar_coverage_card"),
        borderColor = AccentCyan.copy(alpha = 0.35f)
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "پوشش پایدار رادار (Room Cursor #${stats.lastCursor})",
                    style = MaterialTheme.typography.labelLarge,
                    color = StormTextPrimary,
                    fontWeight = FontWeight.Bold
                )
                StatusChip("${"%.0f".format(stats.coveragePercent)}%", AccentCyan)
            }
            LinearProgressIndicator(
                progress = { (stats.coveragePercent / 100.0).toFloat().coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth(),
                color = AccentCyan,
                trackColor = StormSurfaceHighest
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                MetricCell("واجد شرایط", "${stats.totalEligible}", StormTextPrimary, Modifier.weight(1f))
                MetricCell("اسکن‌شده", "${stats.scanned}", BullEmerald, Modifier.weight(1f))
                MetricCell("صف انتظار", "${stats.pending}", WarnAmber, Modifier.weight(1f))
                MetricCell("ناموفق", "${stats.failed}", BearCrimson, Modifier.weight(1f))
                MetricCell("ردشده", "${stats.skipped}", StormTextMuted, Modifier.weight(1f))
            }
            Text(
                text = "آخرین اسکن: $timeStr · صف Broad→Deep ذخیره شده در پایگاه‌داده",
                style = MaterialTheme.typography.labelSmall,
                color = StormTextMuted
            )
        }
    }
}

private fun rememberTimeStr(tsMs: Long): String {
    if (tsMs <= 0L) return "هنوز اسکن نشده"
    return SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(tsMs))
}

@Composable
private fun MetricCell(title: String, value: String, color: Color, modifier: Modifier = Modifier) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)),
        shape = RoundedCornerShape(10.dp),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(text = title, style = MaterialTheme.typography.labelSmall, color = StormTheme.colors.textMuted, maxLines = 1)
            Text(
                text = value,
                style = MonoNumberStyle.copy(fontSize = MaterialTheme.typography.labelMedium.fontSize),
                color = color,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
        }
    }
}

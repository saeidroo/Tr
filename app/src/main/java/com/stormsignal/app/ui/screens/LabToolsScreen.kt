package com.stormsignal.app.ui.screens

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.ModelTraining
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.stormsignal.app.R
import com.stormsignal.app.data.local.SignalHistoryEntity
import com.stormsignal.app.domain.engine.HistoricalBrainEngine
import com.stormsignal.app.domain.engine.TechnicalBrainEngine
import com.stormsignal.app.domain.model.RadarEpisode
import com.stormsignal.app.domain.model.SignalDirection
import com.stormsignal.app.ui.StormUiState
import com.stormsignal.app.ui.theme.StormTheme
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.HorizontalDivider
import androidx.compose.ui.text.style.TextOverflow
import com.stormsignal.app.ui.components.DirectionPill
import com.stormsignal.app.ui.components.MetricBadge
import com.stormsignal.app.ui.components.NeonColorPill
import com.stormsignal.app.ui.components.NeonTableContainer
import com.stormsignal.app.ui.components.NeonTableHeader
import com.stormsignal.app.ui.components.NeonTableRow
import com.stormsignal.app.ui.components.ScoreProgressBar
import com.stormsignal.app.ui.components.SectionHeader
import com.stormsignal.app.ui.components.StormCard
import com.stormsignal.app.ui.theme.AccentCyan
import com.stormsignal.app.ui.theme.AccentCyanSoft
import com.stormsignal.app.ui.theme.BearCrimson
import com.stormsignal.app.ui.theme.BearCrimsonGlow
import com.stormsignal.app.ui.theme.BullEmerald
import com.stormsignal.app.ui.theme.BullEmeraldGlow
import com.stormsignal.app.ui.theme.MonoNumberStyle
import com.stormsignal.app.ui.theme.NeonCyan
import com.stormsignal.app.ui.theme.NeonEmerald
import com.stormsignal.app.ui.theme.NeonGold
import com.stormsignal.app.ui.theme.NeonMagenta
import com.stormsignal.app.ui.theme.NeonPurple
import com.stormsignal.app.ui.theme.StormBorder
import com.stormsignal.app.ui.theme.StormTextMuted
import com.stormsignal.app.ui.theme.StormTextPrimary
import com.stormsignal.app.ui.theme.StormTextSecondary
import com.stormsignal.app.ui.theme.WarnAmber
import com.stormsignal.app.ui.theme.WarnAmberGlow
import com.stormsignal.app.ui.theme.withNeonGlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun LabToolsScreen(
    state: StormUiState,
    episodes: List<RadarEpisode>,
    signalHistory: List<SignalHistoryEntity>,
    onTrainHistoricalLive: () -> Unit,
    onSelectHistoricalTimeframe: (String) -> Unit = {},
    onTrainRadarLive: () -> Unit,
    onDailySelfLearn: () -> Unit,
    onImportHistoryText: (rawText: String, fileName: String) -> Unit,
    onResetModels: () -> Unit,
    onRollbackHistorical: () -> Unit = {},
    onRollbackRadar: () -> Unit = {},
    onClearHistory: () -> Unit,
    onBuildAuditJson: () -> String,
    onOpenSymbol: (String) -> Unit
) {
    val context = LocalContext.current
    var subTab by remember { mutableIntStateOf(0) } // 0=Historical, 1=Radar+Ledger, 2=History+Audit
    var episodeDirTab by remember { mutableIntStateOf(0) } // 0=ALL, 1=PUMP(LONG), 2=DUMP(SHORT)

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                val text = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }.orEmpty()
                val name = uri.lastPathSegment?.substringAfterLast("/") ?: "history.csv"
                onImportHistoryText(text, name)
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Sub-Tab Selector
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("مغز تاریخی", "رادار و دفترچه", "تاریخچه و ممیزی").forEachIndexed { idx, lbl ->
                    FilterChip(
                        selected = subTab == idx,
                        onClick = { subTab = idx },
                        label = { Text(lbl, style = MaterialTheme.typography.labelMedium) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("lab_tab_$idx"),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = AccentCyanSoft,
                            selectedLabelColor = AccentCyan
                        )
                    )
                }
            }
        }

        // Training Progress Indicator
        if (state.trainingProgress.isRunning) {
            item {
                StormCard(borderColor = AccentCyan) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("در حال آموزش ${state.trainingProgress.targetName}...", style = MaterialTheme.typography.titleSmall, color = AccentCyan)
                        LinearProgressIndicator(
                            progress = { state.trainingProgress.progress },
                            modifier = Modifier.fillMaxWidth(),
                            color = AccentCyan
                        )
                        Text(state.trainingProgress.statusTextFa, style = MaterialTheme.typography.bodySmall, color = StormTextSecondary)
                    }
                }
            }
        }

        when (subTab) {
            0 -> {
                // Historical Brain Lab (independent model & validation per timeframe)
                val selectedTf = state.selectedHistoricalTrainTimeframe
                val h = state.historicalModelFor(selectedTf)
                item {
                    SectionHeader(
                        title = "آزمایشگاه آموزش حافظه تاریخی (مستقل هر تایم‌فریم)",
                        subtitle = "تا پیش از اعتبارسنجی مستقل هر تایم‌فریم، خروجی آن INSUFFICIENT_VALIDATION است و رأی نمی‌دهد"
                    )
                    Spacer(Modifier.height(4.dp))
                    LazyRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("hist_tf_selector_row"),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        items(com.stormsignal.app.domain.engine.HistoricalBrainEngine.SUPPORTED_TIMEFRAMES) { tf ->
                            val tfModel = state.historicalModelFor(tf)
                            val dotColor = when (tfModel.metrics.validationStatus) {
                                "VALIDATED_PURGED_OOS" -> BullEmeraldGlow
                                "INSUFFICIENT_VALIDATION" -> BearCrimsonGlow
                                else -> WarnAmberGlow
                            }
                            FilterChip(
                                selected = selectedTf == tf,
                                onClick = { onSelectHistoricalTimeframe(tf) },
                                leadingIcon = {
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(dotColor)
                                    )
                                },
                                label = { Text(tf, style = MonoNumberStyle.copy(fontSize = 12.sp)) },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("hist_tf_chip_$tf"),
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = AccentCyanSoft,
                                    selectedLabelColor = AccentCyan
                                )
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    val tfValidated = com.stormsignal.app.domain.engine.HistoricalBrainEngine.isValidatedForTimeframe(h, selectedTf)
                    val histCardBorder = when {
                        tfValidated -> StormTheme.colors.bull
                        h.metrics.validationStatus == "INSUFFICIENT_VALIDATION" -> StormTheme.colors.bear
                        else -> StormTheme.colors.warn
                    }
                    StormCard(borderColor = histCardBorder) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            val valPillText = when {
                                tfValidated -> "[$selectedTf] اعتبارسنجی Purged OOS معتبر"
                                h.metrics.validationStatus == "INSUFFICIENT_VALIDATION" -> "[$selectedTf] INSUFFICIENT_VALIDATION (بدون رأی)"
                                else -> "[$selectedTf] مدل پایه تأییدنشده (بدون رأی)"
                            }
                            val valPillColor = when {
                                tfValidated -> BullEmeraldGlow
                                h.metrics.validationStatus == "INSUFFICIENT_VALIDATION" -> BearCrimsonGlow
                                else -> WarnAmberGlow
                            }
                            NeonColorPill(text = valPillText, color = valPillColor)
                            Text("${h.version} · ${h.metrics.dataSourceLabel}", style = MaterialTheme.typography.bodySmall, color = AccentCyan)
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                MetricBadge(
                                    "دقت OOS لانگ",
                                    if (h.metrics.oosLongPrecision.isFinite()) "${(h.metrics.oosLongPrecision * 100).toInt()}%" else "—",
                                    if (h.metrics.oosLongPrecision.isFinite()) BullEmeraldGlow else StormTextMuted,
                                    Modifier.weight(1f)
                                )
                                MetricBadge(
                                    "دقت OOS شورت",
                                    if (h.metrics.oosShortPrecision.isFinite()) "${(h.metrics.oosShortPrecision * 100).toInt()}%" else "—",
                                    if (h.metrics.oosShortPrecision.isFinite()) BearCrimsonGlow else StormTextMuted,
                                    Modifier.weight(1f)
                                )
                                MetricBadge("نمونه (${h.metrics.symbolsTrained} ارز)", "${h.metrics.totalSamples}", StormTextPrimary, Modifier.weight(1f))
                            }
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                MetricBadge(
                                    "PF لانگ",
                                    if (h.metrics.oosLongProfitFactor.isFinite()) "${"%.2f".format(h.metrics.oosLongProfitFactor)}" else "—",
                                    when {
                                        !h.metrics.oosLongProfitFactor.isFinite() -> StormTextMuted
                                        h.metrics.oosLongProfitFactor >= 1.1 -> BullEmeraldGlow
                                        else -> WarnAmber
                                    },
                                    Modifier.weight(1f)
                                )
                                MetricBadge(
                                    "PF شورت",
                                    if (h.metrics.oosShortProfitFactor.isFinite()) "${"%.2f".format(h.metrics.oosShortProfitFactor)}" else "—",
                                    when {
                                        !h.metrics.oosShortProfitFactor.isFinite() -> StormTextMuted
                                        h.metrics.oosShortProfitFactor >= 1.1 -> BullEmeraldGlow
                                        else -> WarnAmber
                                    },
                                    Modifier.weight(1f)
                                )
                                MetricBadge("بایاس (L/S)", "${"%+.2f".format(h.longWeights.bias)} / ${"%+.2f".format(h.shortWeights.bias)}", AccentCyan, Modifier.weight(1f))
                            }
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                MetricBadge(
                                    "Brier / ECE",
                                    if (h.metrics.brierScore.isFinite() && h.metrics.calibrationErrorEce.isFinite()) {
                                        "${"%.3f".format(h.metrics.brierScore)} / ${"%.3f".format(h.metrics.calibrationErrorEce)}"
                                    } else "—",
                                    when {
                                        !h.metrics.brierScore.isFinite() -> StormTextMuted
                                        h.metrics.brierScore <= 0.25 -> BullEmeraldGlow
                                        else -> WarnAmber
                                    },
                                    Modifier.weight(1f)
                                )
                                MetricBadge(
                                    "امید / افت",
                                    if (h.metrics.oosNetExpectancyPct.isFinite() && h.metrics.oosMaxDrawdownPct.isFinite()) {
                                        "${"%+.2f".format(h.metrics.oosNetExpectancyPct)}% / -${"%.1f".format(h.metrics.oosMaxDrawdownPct)}%"
                                    } else "—",
                                    when {
                                        !h.metrics.oosNetExpectancyPct.isFinite() -> StormTextMuted
                                        h.metrics.oosNetExpectancyPct >= 0.0 -> BullEmeraldGlow
                                        else -> BearCrimsonGlow
                                    },
                                    Modifier.weight(1f)
                                )
                                MetricBadge(
                                    "بازه 95% CI",
                                    if (h.metrics.winRateCiLowerPct.isFinite() && h.metrics.winRateCiUpperPct.isFinite()) {
                                        "${"%.0f".format(h.metrics.winRateCiLowerPct)}-${"%.0f".format(h.metrics.winRateCiUpperPct)}%"
                                    } else "—",
                                    if (h.metrics.winRateCiLowerPct.isFinite()) AccentCyan else StormTextMuted,
                                    Modifier.weight(1f)
                                )
                            }
                            Text(
                                text = "تفکیک زمانی: Train=${h.metrics.trainSamples} · Val=${h.metrics.validationSamples} · Test=${h.metrics.testSamples} · ${h.regimes.size} رژیم واقعی · ${if (tfValidated) "مشارکت ۳۰٪ در اجماع" else "بدون رأی (اجماع ۵۰/۵۰)"}",
                                style = MaterialTheme.typography.labelSmall,
                                color = StormTextSecondary
                            )

                            Button(
                                onClick = onTrainHistoricalLive,
                                enabled = !state.trainingProgress.isRunning,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("train_historical_live_button"),
                                colors = ButtonDefaults.buttonColors(containerColor = AccentCyan, contentColor = Color(0xFF070B14))
                            ) {
                                Icon(Icons.Rounded.ModelTraining, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("آموزش مستقل تایم‌فریم $selectedTf (Walk-Forward)")
                            }

                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = { filePicker.launch(arrayOf("text/*", "application/json", "*/*")) },
                                    enabled = !state.trainingProgress.isRunning,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("import_csv_json_button"),
                                    border = BorderStroke(1.dp, StormBorder)
                                ) {
                                    Icon(Icons.Rounded.FileUpload, contentDescription = null, tint = AccentCyan, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(stringResource(R.string.action_import_csv), color = StormTextPrimary, style = MaterialTheme.typography.labelMedium)
                                }
                                OutlinedButton(
                                    onClick = onResetModels,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("reset_models_button"),
                                    border = BorderStroke(1.dp, StormBorder)
                                ) {
                                    Icon(Icons.Rounded.RestartAlt, contentDescription = null, tint = WarnAmber, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("کالیبراسیون پایه", color = StormTextPrimary, style = MaterialTheme.typography.labelMedium)
                                }
                            }

                            if (state.canRollbackHistorical) {
                                OutlinedButton(
                                    onClick = onRollbackHistorical,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("rollback_historical_button"),
                                    border = BorderStroke(1.dp, WarnAmber.copy(alpha = 0.65f))
                                ) {
                                    Icon(Icons.Rounded.RestartAlt, contentDescription = null, tint = WarnAmberGlow, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("بازگشت به مدل Champion قبلی (Rollback)", color = WarnAmberGlow, style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }
                    }
                }

                // 12 Feature Weights Visualization
                item {
                    SectionHeader(title = "وزن ۱۲ ویژگی کلیدی مدل تاریخی", subtitle = "تضمین علامت منطقی و متقارن ویژگی‌ها")
                    Spacer(Modifier.height(4.dp))
                    StormCard {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            HistoricalBrainEngine.FEATURE_NAMES_FA.forEachIndexed { i, name ->
                                val wL = h.longWeights.weights.getOrElse(i) { 0.0 }
                                val wS = h.shortWeights.weights.getOrElse(i) { 0.0 }
                                ScoreProgressBar(
                                    label = name,
                                    score0To100 = (kotlin.math.abs(wL) / 1.2 * 100.0).coerceIn(5.0, 100.0),
                                    color = if (wL >= 0) BullEmerald else BearCrimson,
                                    trailingText = "L:${"%+.2f".format(wL)} | S:${"%+.2f".format(wS)}"
                                )
                            }
                        }
                    }
                }

                // Top Regimes from 27-State Table (Colorful Neon Table)
                item {
                    SectionHeader(
                        title = "جدول رنگی ۲۷ رژیم بازار (نمونه‌های برتر)",
                        subtitle = "هموارسازی لاپلاس برای جلوگیری از بایاس نمونه‌های کم",
                        accentColor = NeonPurple
                    )
                    Spacer(Modifier.height(4.dp))
                    val topRegimes = h.regimes.values.sortedByDescending { it.sampleCount }.take(9)
                    NeonTableContainer(accentColor = NeonPurple) {
                        NeonTableHeader(
                            columns = listOf("رژیم و نمونه" to 1.8f, "بازده میانگین" to 0.9f, "نرخ برد L / S" to 1.1f),
                            accentColor = NeonPurple
                        )
                        topRegimes.forEachIndexed { idx, r ->
                            val rCol = if (r.longHitRate >= r.shortHitRate) NeonEmerald else NeonMagenta
                            NeonTableRow(index = idx, accentColor = rCol) {
                                Column(modifier = Modifier.weight(1.8f)) {
                                    Text(r.regimeKey, style = MonoNumberStyle.copy(fontSize = 11.sp), color = StormTextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("${r.sampleCount} نمونه آموزشی", style = MaterialTheme.typography.labelSmall, color = StormTextSecondary)
                                }
                                Text(
                                    text = "${"%+.2f".format(r.avgForwardReturnPct)}%",
                                    style = MonoNumberStyle.copy(fontSize = 11.sp).withNeonGlow(if (r.avgForwardReturnPct >= 0) NeonEmerald else NeonMagenta, 6f, 0.4f),
                                    color = if (r.avgForwardReturnPct >= 0) NeonEmerald else BearCrimsonGlow,
                                    modifier = Modifier.weight(0.9f)
                                )
                                Box(modifier = Modifier.weight(1.1f), contentAlignment = Alignment.CenterEnd) {
                                    NeonColorPill(text = "L${(r.longHitRate * 100).toInt()}% / S${(r.shortHitRate * 100).toInt()}%", color = rCol)
                                }
                            }
                            if (idx < topRegimes.lastIndex) HorizontalDivider(color = StormBorder.copy(alpha = 0.35f))
                        }
                    }
                }
            }

            1 -> {
                // Radar Formula, Walk-Forward Training & Direction-Keyed Episodes Ledger
                val rm = state.radarModel
                item {
                    SectionHeader(
                        title = "فرمول رادار (ATR-Normalized) و خودآموزی روزانه",
                        subtitle = "تمام آستانه‌ها نرمال‌شده با ATR برای دقت یکسان در 15m تا 1w"
                    )
                    Spacer(Modifier.height(4.dp))
                    val radarValidated = rm.metrics.validationStatus == "VALIDATED_PURGED_OOS"
                    val radarStatusCol = if (radarValidated) BullEmeraldGlow else WarnAmber
                    StormCard(borderColor = if (radarValidated) StormTheme.colors.bull else StormTheme.colors.warn) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "نسخه ${rm.version} · ${rm.metrics.symbolsTrained} ارز (${rm.metrics.totalSamples} نمونه)",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = AccentCyan,
                                    modifier = Modifier.weight(1f)
                                )
                                NeonColorPill(text = rm.metrics.validationStatus, color = radarStatusCol)
                            }
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                val pPrecTxt = if (rm.metrics.oosPumpPrecision.isFinite()) "${(rm.metrics.oosPumpPrecision * 100).toInt()}%" else "—"
                                val dPrecTxt = if (rm.metrics.oosDumpPrecision.isFinite()) "${(rm.metrics.oosDumpPrecision * 100).toInt()}%" else "—"
                                val brierTxt = if (rm.metrics.brierScore.isFinite()) "%.3f".format(rm.metrics.brierScore) else "—"
                                val eceTxt = if (rm.metrics.calibrationErrorEce.isFinite()) "%.3f".format(rm.metrics.calibrationErrorEce) else "—"
                                MetricBadge("دقت پامپ OOS", pPrecTxt, if (rm.metrics.oosPumpPrecision.isFinite()) BullEmeraldGlow else StormTextMuted, Modifier.weight(1f))
                                MetricBadge("دقت دامپ OOS", dPrecTxt, if (rm.metrics.oosDumpPrecision.isFinite()) BearCrimsonGlow else StormTextMuted, Modifier.weight(1f))
                                MetricBadge("Brier / ECE", "$brierTxt / $eceTxt", if (rm.metrics.brierScore.isFinite()) AccentCyan else StormTextMuted, Modifier.weight(1f))
                            }
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                val pPfTxt = if (rm.metrics.oosPumpProfitFactor.isFinite()) "%.2f".format(rm.metrics.oosPumpProfitFactor) else "—"
                                val dPfTxt = if (rm.metrics.oosDumpProfitFactor.isFinite()) "%.2f".format(rm.metrics.oosDumpProfitFactor) else "—"
                                val pPfCol = if (rm.metrics.oosPumpProfitFactor.isFinite() && rm.metrics.oosPumpProfitFactor >= 1.50) BullEmeraldGlow else if (rm.metrics.oosPumpProfitFactor.isFinite()) WarnAmber else StormTextMuted
                                val dPfCol = if (rm.metrics.oosDumpProfitFactor.isFinite() && rm.metrics.oosDumpProfitFactor >= 1.50) BullEmeraldGlow else if (rm.metrics.oosDumpProfitFactor.isFinite()) WarnAmber else StormTextMuted
                                MetricBadge("PF پامپ (≥1.5)", "$pPfTxt (${rm.metrics.oosPumpTradeCount})", pPfCol, Modifier.weight(1f))
                                MetricBadge("PF دامپ (≥1.5)", "$dPfTxt (${rm.metrics.oosDumpTradeCount})", dPfCol, Modifier.weight(1f))
                            }
                            val radarTrainSamples = (rm.metrics.totalSamples - rm.metrics.validationSamples - rm.metrics.testSamples).coerceAtLeast(0)
                            Text(
                                text = "تفکیک زمانی: Train=$radarTrainSamples · Val=${rm.metrics.validationSamples} · Test=${rm.metrics.testSamples} · ${if (rm.isChampion && rm.metrics.championPromoted) "Champion تأییدشده" else "تأییدنشده / پیش‌فرض"}",
                                style = MaterialTheme.typography.labelSmall,
                                color = StormTextSecondary
                            )
                            if (rm.metrics.rejectionReasonsFa.isNotEmpty()) {
                                Text(
                                    text = rm.metrics.rejectionReasonsFa.joinToString(" · "),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = WarnAmber
                                )
                            }
                            if (rm.metrics.lastSelfLearnStatusFa.isNotBlank()) {
                                Text(
                                    text = "آخرین خودآموزی: ${rm.metrics.lastSelfLearnStatusFa}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = StormTextSecondary
                                )
                            }
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = onTrainRadarLive,
                                    enabled = !state.trainingProgress.isRunning,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("train_radar_live_button"),
                                    colors = ButtonDefaults.buttonColors(containerColor = AccentCyan, contentColor = Color(0xFF070B14))
                                ) {
                                    Icon(Icons.Rounded.ModelTraining, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("آموزش عمیق ۶۰ ارز", style = MaterialTheme.typography.labelMedium)
                                }
                                OutlinedButton(
                                    onClick = onDailySelfLearn,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("daily_self_learn_button"),
                                    border = BorderStroke(1.dp, BullEmerald.copy(alpha = 0.6f))
                                ) {
                                    Icon(Icons.Rounded.Sync, contentDescription = null, tint = BullEmeraldGlow, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(stringResource(R.string.action_daily_self_learn), color = BullEmeraldGlow, style = MaterialTheme.typography.labelMedium)
                                }
                            }
                            if (state.canRollbackRadar) {
                                OutlinedButton(
                                    onClick = onRollbackRadar,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("rollback_radar_button"),
                                    border = BorderStroke(1.dp, WarnAmber.copy(alpha = 0.65f))
                                ) {
                                    Icon(Icons.Rounded.RestartAlt, contentDescription = null, tint = WarnAmberGlow, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("بازگشت به مدل Champion قبلی رادار (Rollback)", color = WarnAmberGlow, style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }
                    }
                }

                // Feature Lift Table
                item {
                    SectionHeader(title = "قدرت تفکیک (Lift) ۱۰ ویژگی رادار")
                    Spacer(Modifier.height(4.dp))
                    StormCard {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            rm.featureLifts.forEach { f ->
                                ScoreProgressBar(
                                    label = f.nameFa,
                                    score0To100 = (kotlin.math.abs(f.pumpWeight) / 1.0 * 100.0).coerceIn(8.0, 100.0),
                                    color = if (f.pumpWeight >= 0) BullEmerald else WarnAmber,
                                    trailingText = "P:${"%+.2f".format(f.pumpWeight)} | D:${"%+.2f".format(f.dumpWeight)}"
                                )
                            }
                        }
                    }
                }

                // Direction-Keyed Episodes Ledger
                item {
                    SectionHeader(
                        title = "دفترچه اپیزودهای رادار (تفکیک PUMP و DUMP)",
                        subtitle = "کل: ${episodes.size} · موفق: ${episodes.count { it.outcome == "HIT" }} · باز: ${episodes.count { it.outcome == "OPEN" }}"
                    )
                    Spacer(Modifier.height(4.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("همه", "پامپ (LONG)", "دامپ (SHORT)").forEachIndexed { idx, lbl ->
                            FilterChip(
                                selected = episodeDirTab == idx,
                                onClick = { episodeDirTab = idx },
                                label = { Text(lbl, style = MaterialTheme.typography.labelMedium) },
                                modifier = Modifier.testTag("episode_dir_tab_$idx")
                            )
                        }
                    }
                }

                val shownEps = episodes.filter {
                    when (episodeDirTab) {
                        1 -> it.direction == SignalDirection.LONG
                        2 -> it.direction == SignalDirection.SHORT
                        else -> true
                    }
                }
                if (shownEps.isEmpty()) {
                    item {
                        StormCard {
                            Text(
                                "هنوز اپیزودی ثبت نشده است. با اجرای اسکن زنده رادار، فرصت‌های تاییدشده به‌صورت خودکار اینجا ثبت می‌شوند.",
                                style = MaterialTheme.typography.bodySmall,
                                color = StormTextSecondary,
                                modifier = Modifier.padding(14.dp)
                            )
                        }
                    }
                } else {
                    items(shownEps.take(30), key = { it.episodeKey }) { ep ->
                        val pFmt = { p: Double -> TechnicalBrainEngine.formatSmartPrice(p) }
                        val outCol = when (ep.outcome) {
                            "HIT" -> BullEmeraldGlow
                            "MISS" -> BearCrimsonGlow
                            else -> WarnAmberGlow
                        }
                        val pnl = ep.realizedReturnPct
                        val pnlCol = if ((pnl ?: 0.0) >= 0.0) BullEmeraldGlow else BearCrimsonGlow
                        val curP = ep.lastCheckedPrice ?: ep.resolvedPrice
                        StormCard {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text(ep.symbol, style = MaterialTheme.typography.titleSmall, color = StormTextPrimary)
                                        DirectionPill(ep.direction)
                                        Surface(shape = RoundedCornerShape(6.dp), color = AccentCyanSoft) {
                                            Text(
                                                if (ep.sourceType == "SIGNAL") "سیگنال" else "رادار",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = AccentCyan,
                                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                            )
                                        }
                                    }
                                    Text(
                                        "ورود: ${pFmt(ep.entryPrice)}${if (curP != null) " → فعلی: ${pFmt(curP)}" else ""} · امتیاز ${"%.0f".format(ep.scoreAtEntry)}%",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = StormTextSecondary
                                    )
                                    Text(
                                        buildString {
                                            if (ep.targetPrice > 0.0) append("TP ${pFmt(ep.targetPrice)} / SL ${pFmt(ep.stopPrice)} ")
                                            append("· MFE ${"%+.1f".format(ep.mfePct)}% / MAE ${"%+.1f".format(ep.maePct)}%")
                                            if (ep.resolutionReason.isNotBlank()) append(" · ${ep.resolutionReason}")
                                        },
                                        style = MonoNumberStyle.copy(fontSize = 10.5.sp),
                                        color = StormTextMuted
                                    )
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(ep.outcome, style = MonoNumberStyle, color = outCol)
                                    pnl?.let { r ->
                                        Text("${"%+.2f".format(r)}%", style = MonoNumberStyle.copy(fontSize = 11.5.sp), color = pnlCol)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            else -> {
                // Signal History + Audit Bundle JSON Export
                item {
                    SectionHeader(title = "خروجی بسته ممیزی (Audit Bundle JSON)")
                    Spacer(Modifier.height(4.dp))
                    StormCard {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                "شامل وضعیت کامل سه‌مغز، طرح معاملاتی، بک‌تست و وزن‌های کالیبره‌شده مدل‌های تاریخی و رادار (بدون هیچ داده اتوپایلوت).",
                                style = MaterialTheme.typography.bodySmall,
                                color = StormTextSecondary
                            )
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = {
                                        val json = onBuildAuditJson()
                                        val share = Intent(Intent.ACTION_SEND).apply {
                                            type = "application/json"
                                            putExtra(Intent.EXTRA_SUBJECT, "Storm Signal Audit Bundle")
                                            putExtra(Intent.EXTRA_TEXT, json)
                                        }
                                        context.startActivity(Intent.createChooser(share, "اشتراک‌گذاری بسته ممیزی JSON"))
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("export_audit_bundle_button"),
                                    colors = ButtonDefaults.buttonColors(containerColor = AccentCyan, contentColor = Color(0xFF070B14))
                                ) {
                                    Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(stringResource(R.string.action_export_audit))
                                }
                                OutlinedButton(
                                    onClick = onClearHistory,
                                    modifier = Modifier.testTag("clear_history_button"),
                                    border = BorderStroke(1.dp, BearCrimson.copy(alpha = 0.5f))
                                ) {
                                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "پاک کردن تاریخچه", tint = BearCrimsonGlow)
                                }
                            }
                        }
                    }
                }

                item {
                    SectionHeader(title = "تاریخچه سیگنال‌های تحلیل‌شده (${signalHistory.size})")
                }

                if (signalHistory.isEmpty()) {
                    item {
                        StormCard {
                            Text("هنوز تاریخچه‌ای ثبت نشده است.", style = MaterialTheme.typography.bodySmall, color = StormTextSecondary, modifier = Modifier.padding(14.dp))
                        }
                    }
                } else {
                    val fmt = SimpleDateFormat("MM/dd HH:mm", Locale.US)
                    item {
                        NeonTableContainer(accentColor = NeonCyan) {
                            NeonTableHeader(
                                columns = listOf("نماد و خلاصه" to 2.0f, "حکم" to 0.9f, "امتیاز" to 0.8f),
                                accentColor = NeonCyan
                            )
                            signalHistory.forEachIndexed { idx, h ->
                                val dir = runCatching { SignalDirection.valueOf(h.direction) }.getOrDefault(SignalDirection.NEUTRAL)
                                val dCol = when (dir) {
                                    SignalDirection.LONG -> NeonEmerald
                                    SignalDirection.SHORT -> NeonMagenta
                                    SignalDirection.NEUTRAL -> NeonGold
                                }
                                NeonTableRow(
                                    index = idx,
                                    accentColor = dCol,
                                    modifier = Modifier.clickable { onOpenSymbol(h.symbol) }
                                ) {
                                    Column(modifier = Modifier.weight(2.0f)) {
                                        Text(
                                            "${h.symbol} · ${h.interval}",
                                            style = MonoNumberStyle.copy(fontSize = 11.5.sp).withNeonGlow(NeonCyan, 6f, 0.35f),
                                            color = NeonCyan
                                        )
                                        Text(
                                            h.summaryFa,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = StormTextSecondary,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Box(modifier = Modifier.weight(0.9f), contentAlignment = Alignment.Center) {
                                        NeonColorPill(text = h.verdict, color = dCol)
                                    }
                                    Column(modifier = Modifier.weight(0.8f), horizontalAlignment = Alignment.End) {
                                        Text(
                                            "${"%.1f".format(h.unifiedScore)}",
                                            style = MonoNumberStyle.copy(fontSize = 12.sp).withNeonGlow(dCol, 6f, 0.45f),
                                            color = dCol
                                        )
                                        Text(
                                            fmt.format(Date(h.analyzedAtMs)),
                                            style = MonoNumberStyle.copy(fontSize = 9.5.sp),
                                            color = StormTextMuted
                                        )
                                    }
                                }
                                if (idx < signalHistory.lastIndex) HorizontalDivider(color = StormBorder.copy(alpha = 0.35f))
                            }
                        }
                    }
                }
            }
        }

        item { Spacer(Modifier.height(16.dp)) }
    }
}

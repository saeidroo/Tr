package com.stormsignal.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ModelTraining
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.stormsignal.app.R
import com.stormsignal.app.domain.engine.TechnicalBrainEngine
import com.stormsignal.app.domain.model.GenesisApprovalStatus
import com.stormsignal.app.domain.model.MarketTicker
import com.stormsignal.app.domain.model.OpportunityLifecycle
import com.stormsignal.app.domain.model.RadarBucket
import com.stormsignal.app.domain.model.RadarCandidate
import com.stormsignal.app.domain.model.RadarEpisode
import com.stormsignal.app.domain.model.SignalDirection
import com.stormsignal.app.ui.StormUiState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import com.stormsignal.app.ui.components.DirectionPill
import com.stormsignal.app.ui.components.MetricBadge
import com.stormsignal.app.ui.components.NeonColorPill
import com.stormsignal.app.ui.components.NeonTableContainer
import com.stormsignal.app.ui.components.NeonTableHeader
import com.stormsignal.app.ui.components.NeonTableRow
import com.stormsignal.app.ui.components.SectionHeader
import com.stormsignal.app.ui.components.StormCard
import com.stormsignal.app.ui.components.StormRadarCanvas
import com.stormsignal.app.ui.components.directionColor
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
import com.stormsignal.app.ui.theme.StormSurfaceElevated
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
fun RadarScreen(
    state: StormUiState,
    episodes: List<RadarEpisode>,
    initialFilter: String = "ALL",
    onRunScan: () -> Unit,
    onCancelScan: () -> Unit = {},
    onTrainRadarLive: () -> Unit,
    onSelectRadarInterval: (String) -> Unit,
    onToggleExcludeMajors: () -> Unit,
    onRefreshTracking: () -> Unit,
    onEnsureTrackingFresh: () -> Unit,
    onClearTracking: () -> Unit,
    onSelectSymbol: (String) -> Unit
) {
    var selectedFilter by remember(initialFilter) { mutableStateOf(initialFilter) }
    var trackingSubFilter by remember { mutableStateOf("ALL") }
    var sortMode by remember { mutableStateOf("BEST") }

    LaunchedEffect(selectedFilter) {
        if (selectedFilter == "TRACKING") {
            onEnsureTrackingFresh()
        }
    }

    val filters = listOf(
        "ALL" to "همه شکارها",
        "APPROVED" to "تایید جنسیس",
        "PUMP" to "جرقه و پیش‌پامپ",
        "DUMP" to "پیش‌دامپ و دامپ",
        "TRACKING" to "پیگیری معرفی‌شده‌ها (${episodes.size})",
        "GAINERS" to "بیشترین رشد ۲۴h",
        "LOSERS" to "بیشترین افت ۲۴h",
        "NEW" to "نوظهور و کوچک‌مارکت"
    )

    val scan = state.radarScan
    val candidates = scan?.candidates.orEmpty()

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("radar_lazy_column"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            SectionHeader(
                title = "رادار شکار حرکت اول (کل بازار)",
                subtitle = if (state.excludeMajorCoins) "اسکن چرخشی کل بازار بدون کوین‌های مشهور و بزرگ" else "اسکن کل بازار شامل ارزهای شاخص و کوچک‌مارکت",
                trailing = {
                    if (state.isRadarScanning) {
                        OutlinedButton(
                            onClick = onCancelScan,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("radar_stop_scan_button"),
                            border = BorderStroke(1.dp, BearCrimson.copy(alpha = 0.85f)),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = BearCrimsonGlow)
                        ) {
                            Icon(
                                Icons.Rounded.Stop,
                                contentDescription = stringResource(R.string.action_stop_scan),
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(stringResource(R.string.action_stop_scan), style = MaterialTheme.typography.labelMedium)
                        }
                    } else {
                        Button(
                            onClick = onRunScan,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("radar_scan_button"),
                            colors = ButtonDefaults.buttonColors(containerColor = AccentCyan, contentColor = Color(0xFF070B14))
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(stringResource(R.string.action_scan_radar_full), style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            )
        }

        if (state.isRadarScanning) {
            item {
                val prog = state.radarScanProgress
                val fraction = if (prog.totalEligible > 0) {
                    (prog.processed.toFloat() / prog.totalEligible.toFloat()).coerceIn(0f, 1f)
                } else null
                val pctInt = if (fraction != null) (fraction * 100f).toInt() else 0
                StormCard(
                    borderColor = AccentCyan.copy(alpha = 0.65f),
                    modifier = Modifier.testTag("radar_progress_card")
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = AccentCyan
                                )
                                Text(
                                    text = "در حال اسکن کامل کل بازار...",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = AccentCyan,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Text(
                                text = if (fraction != null) "$pctInt%" else "...",
                                style = MonoNumberStyle.copy(fontSize = 14.sp, fontWeight = FontWeight.Bold),
                                color = AccentCyan
                            )
                        }
                        if (fraction != null) {
                            LinearProgressIndicator(
                                progress = { fraction },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(3.dp)),
                                color = AccentCyan,
                                trackColor = StormSurfaceElevated
                            )
                        } else {
                            LinearProgressIndicator(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(3.dp)),
                                color = AccentCyan,
                                trackColor = StormSurfaceElevated
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            MetricBadge(
                                label = "بررسی‌شده",
                                value = if (prog.totalEligible > 0) "${prog.processed}/${prog.totalEligible}" else "—",
                                valueColor = AccentCyan,
                                modifier = Modifier.weight(1f)
                            )
                            MetricBadge(
                                label = "باقیمانده",
                                value = if (prog.totalEligible > 0) "${prog.pending}" else "—",
                                valueColor = StormTextPrimary,
                                modifier = Modifier.weight(1f)
                            )
                            MetricBadge(
                                label = "ناموفق/ردشده",
                                value = "${prog.failed + prog.skipped}",
                                valueColor = if (prog.failed + prog.skipped > 0) WarnAmber else StormTextSecondary,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (prog.statusTextFa.isNotBlank()) {
                            Text(
                                text = prog.statusTextFa,
                                style = MaterialTheme.typography.labelSmall,
                                color = StormTextSecondary
                            )
                        }
                        Text(
                            text = "نتایج نهایی فقط پس از تکمیل ۱۰۰٪ کل اسکن نمایش داده می‌شوند.",
                            style = MaterialTheme.typography.labelSmall,
                            color = StormTextMuted
                        )
                    }
                }
            }
        }

        // Live Global Market Trend Strip
        state.marketTrend?.let { mt ->
            if (mt.totalCoinsEvaluated > 0) {
                item {
                    val mtCol = directionColor(mt.direction)
                    StormCard(borderColor = mtCol.copy(alpha = 0.45f)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "روند کل بازار: ${mt.regimeLabelFa}",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = mtCol,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "سبز ${mt.advancingPct.toInt()}% · میانه ${"%+.1f".format(mt.medianChange24hPct)}% · برتری آلت ${mt.altOutperformPct.toInt()}%",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = StormTextSecondary
                                )
                            }
                            DirectionPill(mt.direction, "${"%.0f".format(mt.score0To100)}/100")
                        }
                    }
                }
            }
        }

        // Animated Radar Scope Canvas (keeps sweep empty during active full scan for final-only reveal)
        item {
            StormRadarCanvas(candidates = if (state.isRadarScanning) emptyList() else candidates)
        }

        // Radar AI Model V7.0 Status & On-Device Deep Trainer Card
        item {
            val rm = state.radarModel
            val samplesLabel = if (rm.metrics.totalSamples >= 1000) {
                "${"%.1f".format(rm.metrics.totalSamples / 1000.0)}K"
            } else "${rm.metrics.totalSamples}"
            StormCard(borderColor = AccentCyan.copy(alpha = 0.35f)) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "مغز یادگیرنده رادار (${rm.version.substringBeforeLast("-").ifBlank { rm.version }})",
                                style = MaterialTheme.typography.labelLarge,
                                color = AccentCyan,
                                fontWeight = FontWeight.Bold
                            )
                            val pTxt = if (rm.metrics.oosPumpPrecision.isFinite()) "${(rm.metrics.oosPumpPrecision * 100).toInt()}%" else "—"
                            val dTxt = if (rm.metrics.oosDumpPrecision.isFinite()) "${(rm.metrics.oosDumpPrecision * 100).toInt()}%" else "—"
                            Text(
                                text = "${rm.metrics.validationStatus} · ${rm.metrics.symbolsTrained} ارز · $samplesLabel نمونه · دقت پامپ $pTxt / دامپ $dTxt",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (rm.metrics.validationStatus == "VALIDATED_PURGED_OOS") StormTextSecondary else WarnAmber
                            )
                        }
                        OutlinedButton(
                            onClick = onTrainRadarLive,
                            enabled = !state.trainingProgress.isRunning,
                            modifier = Modifier.testTag("radar_quick_train_button"),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            border = BorderStroke(1.dp, AccentCyan.copy(alpha = 0.6f))
                        ) {
                            Icon(Icons.Rounded.ModelTraining, contentDescription = null, tint = AccentCyan, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("آموزش ۶۰ ارز", color = AccentCyan, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                    if (state.trainingProgress.isRunning) {
                        LinearProgressIndicator(
                            progress = { state.trainingProgress.progress },
                            modifier = Modifier.fillMaxWidth(),
                            color = AccentCyan
                        )
                        Text(state.trainingProgress.statusTextFa, style = MaterialTheme.typography.labelSmall, color = StormTextSecondary)
                    }
                }
            }
        }

        // Whole-Market Mode Switch + Summary counters
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = state.excludeMajorCoins,
                    onClick = onToggleExcludeMajors,
                    leadingIcon = {
                        Icon(Icons.Rounded.Public, contentDescription = null, modifier = Modifier.size(16.dp))
                    },
                    label = {
                        Text(
                            text = if (state.excludeMajorCoins) {
                                "حالت کل بازار فعال (حذف کوین‌های مشهور مثل BTC/ETH/SOL)"
                            } else {
                                "نمایش همه ارزها (شامل کوین‌های مشهور)"
                            },
                            style = MaterialTheme.typography.labelMedium
                        )
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("toggle_exclude_majors"),
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = AccentCyanSoft,
                        selectedLabelColor = AccentCyan
                    )
                )

                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("radar_tf_row"),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    item {
                        Text("تایم اسکن:", style = MaterialTheme.typography.labelSmall, color = StormTextSecondary)
                    }
                    items(
                        listOf(
                            "4h" to "4h (بهینه)",
                            "1h" to "1h",
                            "15m" to "15m",
                            "1d" to "1d",
                            "1w" to "1w"
                        )
                    ) { (tf, label) ->
                        FilterChip(
                            selected = state.radarInterval == tf,
                            onClick = { onSelectRadarInterval(tf) },
                            label = { Text(label, style = MonoNumberStyle.copy(fontSize = 11.sp)) },
                            modifier = Modifier.testTag("radar_tf_$tf"),
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = AccentCyanSoft,
                                selectedLabelColor = AccentCyan
                            )
                        )
                    }
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val scannedBadge = if (state.isRadarScanning) {
                        val p = state.radarScanProgress
                        if (p.totalEligible > 0) "${p.processed}/${p.totalEligible}" else "..."
                    } else "${scan?.totalTickersScanned ?: 0}"
                    val pumpBadge = if (state.isRadarScanning) "—" else "${candidates.count { it.direction == SignalDirection.LONG }}"
                    val dumpBadge = if (state.isRadarScanning) "—" else "${candidates.count { it.direction == SignalDirection.SHORT }}"
                    MetricBadge("کل بازار اسکن‌شده", scannedBadge, AccentCyan, Modifier.weight(1f))
                    MetricBadge("جرقه/پامپ", pumpBadge, BullEmeraldGlow, Modifier.weight(1f))
                    MetricBadge("هشدار دامپ", dumpBadge, BearCrimsonGlow, Modifier.weight(1f))
                }
            }
        }

        // Filter Chips
        item {
            LazyRow(
                modifier = Modifier.testTag("radar_filter_row"),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(filters) { (key, label) ->
                    FilterChip(
                        selected = selectedFilter == key,
                        onClick = { selectedFilter = key },
                        label = { Text(label, style = MaterialTheme.typography.labelMedium) },
                        modifier = Modifier.testTag("radar_filter_$key"),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = AccentCyanSoft,
                            selectedLabelColor = AccentCyan
                        )
                    )
                }
            }
        }

        // Persistent Room-backed Radar Coverage & Cursor Card
        item {
            com.stormsignal.app.ui.components.RadarCoverageCard(stats = state.radarCoverage)
        }

        state.radarError?.let { err ->
            item {
                StormCard(borderColor = BearCrimson) {
                    Text(err, style = MaterialTheme.typography.bodySmall, color = BearCrimsonGlow, modifier = Modifier.padding(14.dp))
                }
            }
        }

        when (selectedFilter) {
            "TRACKING" -> {
                val closedEps = episodes.filter { it.outcome == "HIT" || it.outcome == "MISS" }
                val hitCount = closedEps.count { it.outcome == "HIT" }
                val missCount = closedEps.count { it.outcome == "MISS" }
                val winRate = if (closedEps.isNotEmpty()) (hitCount.toDouble() / closedEps.size) * 100.0 else 0.0
                val avgPnl = episodes.mapNotNull { it.realizedReturnPct }.let {
                    if (it.isEmpty()) 0.0 else it.average()
                }
                val openCount = episodes.count { it.outcome == "OPEN" }

                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            MetricBadge("کل معرفی‌ها", "${episodes.size} ($openCount باز)", AccentCyan, Modifier.weight(1f))
                            MetricBadge("وین‌ریت نهایی", "${"%.0f".format(winRate)}%", if (winRate >= 50) BullEmeraldGlow else WarnAmber, Modifier.weight(1f))
                            MetricBadge("میانگین سود/زیان", "${"%+.2f".format(avgPnl)}%", if (avgPnl >= 0) BullEmeraldGlow else BearCrimsonGlow, Modifier.weight(1f))
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedButton(
                                onClick = onRefreshTracking,
                                enabled = !state.isTrackingRefreshing,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("refresh_tracking_button"),
                                border = BorderStroke(1.dp, BullEmerald.copy(alpha = 0.6f))
                            ) {
                                if (state.isTrackingRefreshing) {
                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = BullEmeraldGlow)
                                } else {
                                    Icon(Icons.Rounded.Sync, contentDescription = null, tint = BullEmeraldGlow, modifier = Modifier.size(16.dp))
                                }
                                Spacer(Modifier.width(6.dp))
                                Text("به‌روزرسانی زنده و بررسی TP/SL", color = BullEmeraldGlow, style = MaterialTheme.typography.labelMedium)
                            }
                            if (episodes.isNotEmpty()) {
                                IconButton(
                                    onClick = onClearTracking,
                                    modifier = Modifier.testTag("clear_tracking_button")
                                ) {
                                    Icon(
                                        Icons.Rounded.DeleteOutline,
                                        contentDescription = "پاک‌کردن لیست پیگیری",
                                        tint = BearCrimsonGlow
                                    )
                                }
                            }
                        }

                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            val subFilters = listOf(
                                "ALL" to "همه (${episodes.size})",
                                "OPEN" to "باز ($openCount)",
                                "HIT" to "موفق ($hitCount)",
                                "MISS" to "ناموفق ($missCount)"
                            )
                            items(subFilters) { (k, lbl) ->
                                FilterChip(
                                    selected = trackingSubFilter == k,
                                    onClick = { trackingSubFilter = k },
                                    label = { Text(lbl, style = MaterialTheme.typography.labelSmall) },
                                    modifier = Modifier.testTag("tracking_subfilter_$k"),
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = AccentCyanSoft,
                                        selectedLabelColor = AccentCyan
                                    )
                                )
                            }
                        }
                    }
                }

                val filteredEpisodes = when (trackingSubFilter) {
                    "OPEN" -> episodes.filter { it.outcome == "OPEN" }
                    "HIT" -> episodes.filter { it.outcome == "HIT" }
                    "MISS" -> episodes.filter { it.outcome == "MISS" }
                    else -> episodes
                }

                if (filteredEpisodes.isEmpty()) {
                    item {
                        StormCard {
                            Box(modifier = Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) {
                                Text(
                                    if (episodes.isEmpty()) {
                                        "هنوز ارزی برای پیگیری ثبت نشده است. با اسکن رادار یا دکمه «ثبت در پیگیری زنده» در صفحه تحلیل، ارزها اینجا ردیابی می‌شوند."
                                    } else {
                                        "موردی با وضعیت انتخاب‌شده در لیست پیگیری وجود ندارد."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = StormTextSecondary
                                )
                            }
                        }
                    }
                } else {
                    items(filteredEpisodes, key = { it.episodeKey }) { ep ->
                        RadarTrackingCard(episode = ep, onClick = { onSelectSymbol(ep.symbol) })
                    }
                }
            }
            "GAINERS", "LOSERS", "NEW" -> if (state.isRadarScanning) {
                item {
                    StormCard(
                        borderColor = AccentCyan.copy(alpha = 0.35f),
                        modifier = Modifier.testTag("radar_waiting_full_scan_card")
                    ) {
                        Box(modifier = Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Rounded.Radar, contentDescription = null, tint = AccentCyan)
                                Text(
                                    text = "در حال اسکن کامل بازار — نتایج نهایی پس از اتمام ۱۰۰٪ نمایش داده می‌شوند.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = StormTextSecondary,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                }
            } else {
                val (list, accent, badge) = when (selectedFilter) {
                    "GAINERS" -> Triple(scan?.topGainers.orEmpty(), NeonEmerald, null)
                    "LOSERS" -> Triple(scan?.topLosers.orEmpty(), NeonMagenta, null)
                    else -> Triple(scan?.newListings.orEmpty(), NeonPurple, "کوچک‌مارکت")
                }
                item {
                    NeonTickerTable(
                        tickers = list,
                        accentColor = accent,
                        badgeText = badge,
                        onSelect = onSelectSymbol
                    )
                }
            }
            else -> if (state.isRadarScanning) {
                item {
                    StormCard(
                        borderColor = AccentCyan.copy(alpha = 0.35f),
                        modifier = Modifier.testTag("radar_waiting_full_scan_card")
                    ) {
                        Box(modifier = Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Rounded.Radar, contentDescription = null, tint = AccentCyan)
                                Text(
                                    text = "در حال جمع‌آوری و ارزیابی تمام ارزهای واجد شرایط — لیست نهایی فقط پس از پایان ۱۰۰٪ نمایش داده می‌شود.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = StormTextSecondary,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                }
            } else {
                val baseFiltered = when (selectedFilter) {
                    "APPROVED" -> candidates.filter {
                        it.direction != SignalDirection.NEUTRAL &&
                            it.genesisAudit?.approvalStatus == GenesisApprovalStatus.APPROVED
                    }
                    "PUMP" -> candidates.filter { it.direction == SignalDirection.LONG }
                    "DUMP" -> candidates.filter { it.direction == SignalDirection.SHORT }
                    else -> candidates
                }
                val filtered = when (sortMode) {
                    "SCORE" -> baseFiltered.sortedByDescending { it.unifiedScore }
                    "PUMP" -> baseFiltered.sortedByDescending { it.pumpScore }
                    "DUMP" -> baseFiltered.sortedByDescending { it.dumpScore }
                    "RVOL" -> baseFiltered.sortedByDescending { it.rvol.takeIf { v -> v.isFinite() } ?: Double.NEGATIVE_INFINITY }
                    "RS" -> baseFiltered.sortedByDescending { it.rsVsBtcPct }
                    else -> baseFiltered
                }
                if (baseFiltered.isNotEmpty()) {
                    item {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            item {
                                Text("مرتب‌سازی:", style = MaterialTheme.typography.labelSmall, color = StormTextMuted)
                            }
                            items(
                                listOf(
                                    "BEST" to "بهترین شکار",
                                    "SCORE" to "بالاترین نمره",
                                    "PUMP" to "بیشترین پامپ",
                                    "DUMP" to "بیشترین دامپ",
                                    "RVOL" to "انفجار حجم",
                                    "RS" to "قدرت RS"
                                )
                            ) { (key, lbl) ->
                                FilterChip(
                                    selected = sortMode == key,
                                    onClick = { sortMode = key },
                                    label = { Text(lbl, style = MaterialTheme.typography.labelSmall) },
                                    modifier = Modifier.testTag("radar_sort_$key"),
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = AccentCyanSoft,
                                        selectedLabelColor = AccentCyan
                                    )
                                )
                            }
                        }
                    }
                }
                if (filtered.isEmpty()) {
                    item {
                        StormCard {
                            Box(modifier = Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Icon(Icons.Rounded.Radar, contentDescription = null, tint = StormTextMuted)
                                    Text("موردی در این دسته یافت نشد. دکمه اسکن کامل بازار را لمس کنید.", style = MaterialTheme.typography.bodySmall, color = StormTextSecondary)
                                }
                            }
                        }
                    }
                } else {
                    items(filtered, key = { it.symbol }) { cand ->
                        RadarCandidateCard(candidate = cand, onClick = { onSelectSymbol(cand.symbol) })
                    }
                }
            }
        }

        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun RadarTrackingCard(
    episode: RadarEpisode,
    onClick: () -> Unit
) {
    val pFmt = { p: Double -> TechnicalBrainEngine.formatSmartPrice(p) }
    val statusColor = when (episode.outcome) {
        "HIT" -> BullEmeraldGlow
        "MISS" -> BearCrimsonGlow
        else -> WarnAmberGlow
    }
    val statusLabel = when (episode.outcome) {
        "HIT" -> "تارگت خورد (HIT)"
        "MISS" -> "استاپ/ابطال (MISS)"
        else -> "در جریان (OPEN)"
    }
    val curPrice = episode.lastCheckedPrice ?: episode.resolvedPrice ?: episode.entryPrice
    val pnl = episode.realizedReturnPct ?: 0.0
    val pnlColor = if (pnl >= 0.0) BullEmeraldGlow else BearCrimsonGlow
    val dateStr = remember(episode.openedAtMs) {
        SimpleDateFormat("MM/dd HH:mm", Locale.US).format(Date(episode.openedAtMs))
    }

    StormCard(
        borderColor = statusColor.copy(alpha = 0.55f),
        modifier = Modifier
            .clickable(onClick = onClick)
            .testTag("tracked_item_${episode.symbol}")
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(episode.symbol, style = MaterialTheme.typography.titleMedium, color = StormTextPrimary, fontWeight = FontWeight.Bold)
                    DirectionPill(episode.direction)
                    Surface(shape = RoundedCornerShape(6.dp), color = AccentCyanSoft) {
                        Text(
                            text = if (episode.sourceType == "SIGNAL") "سیگنال" else "رادار",
                            style = MaterialTheme.typography.labelSmall,
                            color = AccentCyan,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text("${"%+.2f".format(pnl)}%", style = MonoNumberStyle.copy(fontSize = 15.sp), color = pnlColor)
                    Text(statusLabel, style = MaterialTheme.typography.labelSmall, color = statusColor)
                }
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                MetricBadge("ورود", pFmt(episode.entryPrice), StormTextPrimary, Modifier.weight(1f))
                MetricBadge("فعلی", pFmt(curPrice), pnlColor, Modifier.weight(1f))
                MetricBadge("MFE / MAE", "${"%+.1f".format(episode.mfePct)}% / ${"%+.1f".format(episode.maePct)}%", AccentCyan, Modifier.weight(1f))
            }

            if (episode.netReturnAfterFeePct != null || episode.resolutionReason.isNotBlank() || episode.genesisApprovalStatus != "UNKNOWN") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = buildString {
                            episode.netReturnAfterFeePct?.let { append("سود خالص پس از کارمزد: ${"%+.2f".format(it)}% ") }
                            if (episode.resolutionReason.isNotBlank()) append("· ${episode.resolutionReason}")
                        },
                        style = MonoNumberStyle.copy(fontSize = 10.sp),
                        color = StormTextSecondary
                    )
                    if (episode.genesisApprovalStatus != "UNKNOWN") {
                        NeonColorPill(
                            text = if (episode.genesisApprovalStatus == "APPROVED") "تایید جنسیس" else "رد جنسیس",
                            color = if (episode.genesisApprovalStatus == "APPROVED") BullEmeraldGlow else WarnAmberGlow
                        )
                    }
                }
            }

            // Visual SL -> Entry -> TP progress bar
            if (episode.targetPrice > 0.0 && episode.stopPrice > 0.0 && episode.targetPrice != episode.stopPrice) {
                val span = kotlin.math.abs(episode.targetPrice - episode.stopPrice).coerceAtLeast(1e-9)
                val progress = if (episode.direction == SignalDirection.LONG) {
                    ((curPrice - episode.stopPrice) / span).coerceIn(0.03, 1.0).toFloat()
                } else {
                    ((episode.stopPrice - curPrice) / span).coerceIn(0.03, 1.0).toFloat()
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(99.dp))
                        .background(StormSurfaceElevated)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(progress)
                            .height(6.dp)
                            .clip(RoundedCornerShape(99.dp))
                            .background(statusColor)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val tpText = if (episode.targetPrice > 0.0) "TP1 ${pFmt(episode.targetPrice)}" else ""
                val tp2Text = if (episode.tp2Price > 0.0) "TP2 ${pFmt(episode.tp2Price)}" else ""
                val slText = if (episode.stopPrice > 0.0) "SL ${pFmt(episode.stopPrice)}" else ""
                Text(
                    text = listOf(tpText, tp2Text, slText).filter { it.isNotEmpty() }.joinToString(" · ").ifBlank { episode.bucket },
                    style = MonoNumberStyle.copy(fontSize = 10.5.sp),
                    color = StormTextSecondary
                )
                Text("ثبت: $dateStr", style = MonoNumberStyle.copy(fontSize = 10.sp), color = StormTextMuted)
            }
        }
    }
}

@Composable
private fun RadarCandidateCard(
    candidate: RadarCandidate,
    onClick: () -> Unit
) {
    val borderCol = when (candidate.bucket) {
        RadarBucket.EARLY_IGNITION -> BullEmerald.copy(alpha = 0.65f)
        RadarBucket.PRE_PUMP -> BullEmerald.copy(alpha = 0.4f)
        RadarBucket.ACTIVE_DUMP, RadarBucket.PRE_DUMP -> BearCrimson.copy(alpha = 0.55f)
        else -> StormBorder
    }
    val tierText = when (candidate.marketTier) {
        "SMALL" -> "کوچک"
        "MID" -> "میانه"
        else -> "بزرگ"
    }

    val gradeColor = when (candidate.huntGrade) {
        "S" -> BullEmeraldGlow
        "A" -> AccentCyan
        "B" -> WarnAmberGlow
        else -> StormTextMuted
    }
    val scoreColor = when {
        candidate.direction == SignalDirection.LONG && candidate.unifiedScore >= 65.0 -> BullEmeraldGlow
        candidate.direction == SignalDirection.SHORT && candidate.unifiedScore >= 65.0 -> BearCrimsonGlow
        candidate.unifiedScore >= 58.0 -> AccentCyan
        else -> StormTextSecondary
    }

    StormCard(
        borderColor = borderCol,
        modifier = Modifier
            .clickable(onClick = onClick)
            .testTag("radar_item_${candidate.symbol}")
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        candidate.symbol,
                        style = MaterialTheme.typography.titleMedium.withNeonGlow(gradeColor, 9f, 0.45f),
                        color = StormTextPrimary,
                        fontWeight = FontWeight.Bold
                    )
                    NeonColorPill(text = "رتبه ${candidate.huntGrade}", color = gradeColor)
                    NeonColorPill(text = tierText, color = NeonCyan)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text("$${TechnicalBrainEngine.formatSmartPrice(candidate.price)}", style = MonoNumberStyle, color = StormTextPrimary)
                    Text(
                        "${"%+.2f".format(candidate.change24hPct)}%",
                        style = MonoNumberStyle.copy(fontSize = 11.sp).withNeonGlow(if (candidate.change24hPct >= 0) NeonEmerald else NeonMagenta, 7f, 0.45f),
                        color = if (candidate.change24hPct >= 0) NeonEmerald else BearCrimsonGlow
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                DirectionPill(candidate.direction, candidate.bucket.labelFa)
                Text(
                    text = "نمره رادار: ${"%.0f".format(candidate.unifiedScore)}/100",
                    style = MonoNumberStyle.copy(fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        .withNeonGlow(scoreColor, 9f, 0.55f),
                    color = scoreColor
                )
            }

            val lifeCol = when (candidate.lifecycle) {
                OpportunityLifecycle.EARLY -> NeonEmerald
                OpportunityLifecycle.CONFIRMED -> AccentCyan
                OpportunityLifecycle.LATE -> WarnAmberGlow
                OpportunityLifecycle.FAILED -> BearCrimsonGlow
                OpportunityLifecycle.INSUFFICIENT_EVIDENCE -> StormTextMuted
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                NeonColorPill(text = candidate.lifecycle.labelFa, color = lifeCol)
                candidate.genesisAudit?.let { ga ->
                    val gaCol = when (ga.approvalStatus) {
                        GenesisApprovalStatus.APPROVED -> BullEmeraldGlow
                        GenesisApprovalStatus.REJECTED -> WarnAmberGlow
                        GenesisApprovalStatus.UNKNOWN -> StormTextMuted
                    }
                    NeonColorPill(
                        text = "${ga.approvalStatus.labelFa} (${ga.evidenceScore0To100.toInt()}%)",
                        color = gaCol
                    )
                }
            }

            Text(candidate.reasonFa, style = MaterialTheme.typography.bodySmall, color = StormTextSecondary)

            candidate.genesisAudit?.let { ga ->
                val auditSummary = buildString {
                    if (ga.positiveEvidenceFa.isNotEmpty()) append("مثبت: ${ga.positiveEvidenceFa.first()} ")
                    if (ga.negativeEvidenceFa.isNotEmpty()) append("· هشدار: ${ga.negativeEvidenceFa.first()}")
                }.trim()
                if (auditSummary.isNotEmpty()) {
                    Text(
                        text = "ممیزی مستقل جنسیس: $auditSummary",
                        style = MaterialTheme.typography.labelSmall,
                        color = StormTextMuted,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                MetricBadge("پامپ", "${"%.0f".format(candidate.pumpScore)}%", BullEmeraldGlow, Modifier.weight(1f))
                MetricBadge("دامپ", "${"%.0f".format(candidate.dumpScore)}%", BearCrimsonGlow, Modifier.weight(1f))
                MetricBadge("تکنیکال", "${"%.1f".format(candidate.techScore10)}/10", if (candidate.techScore10 >= 5.5) BullEmeraldGlow else if (candidate.techScore10 <= 4.5) BearCrimsonGlow else StormTextPrimary, Modifier.weight(1f))
                MetricBadge("تاریخی", "${"%.1f".format(candidate.histScore10)}/10", if (candidate.histScore10 >= 5.5) BullEmeraldGlow else if (candidate.histScore10 <= 4.5) BearCrimsonGlow else StormTextPrimary, Modifier.weight(1f))
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "RVOL ${if (candidate.rvol.isFinite()) "${"%.1f".format(candidate.rvol)}x" else "—"} · RSI ${if (candidate.rsi14.isFinite()) "%.0f".format(candidate.rsi14) else "—"} · RS ${"%+.1f".format(candidate.rsVsBtcPct)}%",
                    style = MonoNumberStyle.copy(fontSize = 10.5.sp),
                    color = if (candidate.rsVsBtcPct >= 1.0) BullEmeraldGlow else if (candidate.rsVsBtcPct <= -1.0) BearCrimsonGlow else StormTextSecondary
                )
                if (candidate.targetPct > 0.0 && candidate.stopPct > 0.0) {
                    Text(
                        text = "TP ~${"%.1f".format(candidate.targetPct)}% · SL ~${"%.1f".format(candidate.stopPct)}%",
                        style = MonoNumberStyle.copy(fontSize = 10.5.sp),
                        color = StormTextMuted
                    )
                }
            }
        }
    }
}

@Composable
private fun NeonTickerTable(
    tickers: List<MarketTicker>,
    accentColor: Color,
    badgeText: String? = null,
    onSelect: (String) -> Unit
) {
    if (tickers.isEmpty()) {
        StormCard {
            Text(
                "لیست خالی است؛ دکمه اسکن زنده رادار را لمس کنید.",
                style = MaterialTheme.typography.bodySmall,
                color = StormTextSecondary,
                modifier = Modifier.padding(14.dp)
            )
        }
        return
    }
    NeonTableContainer(accentColor = accentColor) {
        NeonTableHeader(
            columns = listOf("نماد و حجم ۲۴h" to 1.8f, "قیمت" to 1.0f, "تغییر ۲۴h" to 0.9f),
            accentColor = accentColor
        )
        tickers.forEachIndexed { idx, t ->
            val chgCol = if (t.change24hPct >= 0) NeonEmerald else NeonMagenta
            NeonTableRow(
                index = idx,
                accentColor = chgCol,
                modifier = Modifier
                    .clickable { onSelect(t.symbol) }
                    .testTag("ticker_item_${t.symbol}")
            ) {
                Column(modifier = Modifier.weight(1.8f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text(t.symbol, style = MaterialTheme.typography.titleSmall, color = StormTextPrimary, maxLines = 1)
                        if (badgeText != null) NeonColorPill(text = badgeText, color = NeonPurple)
                    }
                    Text(
                        "حجم $${"%.1f".format(t.quoteVolume24h / 1e6)}M · ${t.source}",
                        style = MaterialTheme.typography.labelSmall,
                        color = StormTextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = "$${TechnicalBrainEngine.formatSmartPrice(t.price)}",
                    style = MonoNumberStyle.copy(fontSize = 12.sp),
                    color = StormTextPrimary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1.0f),
                    maxLines = 1
                )
                Box(modifier = Modifier.weight(0.9f), contentAlignment = Alignment.CenterEnd) {
                    NeonColorPill(text = "${"%+.2f".format(t.change24hPct)}%", color = chgCol)
                }
            }
            if (idx < tickers.lastIndex) HorizontalDivider(color = StormBorder.copy(alpha = 0.35f))
        }
    }
}

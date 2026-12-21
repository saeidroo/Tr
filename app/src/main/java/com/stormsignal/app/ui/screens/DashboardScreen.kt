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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoGraph
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.stormsignal.app.R
import com.stormsignal.app.domain.engine.TechnicalBrainEngine
import com.stormsignal.app.domain.model.GlanceAsset
import com.stormsignal.app.domain.model.RadarEpisode
import com.stormsignal.app.domain.model.SignalDirection
import com.stormsignal.app.ui.StormUiState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.ui.text.style.TextAlign
import com.stormsignal.app.ui.components.CompactCarbonForecastStrip
import com.stormsignal.app.ui.components.DirectionPill
import com.stormsignal.app.ui.components.MetricBadge
import com.stormsignal.app.ui.components.NeonColorPill
import com.stormsignal.app.ui.components.NeonTableContainer
import com.stormsignal.app.ui.components.NeonTableHeader
import com.stormsignal.app.ui.components.NeonTableRow
import com.stormsignal.app.ui.components.ScoreProgressBar
import com.stormsignal.app.ui.components.SectionHeader
import com.stormsignal.app.ui.components.StormCard
import com.stormsignal.app.ui.components.directionColor
import com.stormsignal.app.ui.components.verdictColor
import com.stormsignal.app.ui.theme.AccentCyan
import com.stormsignal.app.ui.theme.AccentCyanSoft
import com.stormsignal.app.ui.theme.BearCrimson
import com.stormsignal.app.ui.theme.BearCrimsonGlow
import com.stormsignal.app.ui.theme.BullEmerald
import com.stormsignal.app.ui.theme.BullEmeraldGlow
import com.stormsignal.app.ui.theme.BullEmeraldSoft
import com.stormsignal.app.ui.theme.MonoLargeStyle
import com.stormsignal.app.ui.theme.MonoNumberStyle
import com.stormsignal.app.ui.theme.NeonCyan
import com.stormsignal.app.ui.theme.NeonEmerald
import com.stormsignal.app.ui.theme.NeonGold
import com.stormsignal.app.ui.theme.NeonMagenta
import com.stormsignal.app.ui.theme.NeonPurple
import com.stormsignal.app.ui.theme.StormBorder
import com.stormsignal.app.ui.theme.StormSurface
import com.stormsignal.app.ui.theme.StormSurfaceElevated
import com.stormsignal.app.ui.theme.StormTextMuted
import com.stormsignal.app.ui.theme.StormTextPrimary
import com.stormsignal.app.ui.theme.StormTextSecondary
import com.stormsignal.app.ui.theme.WarnAmber
import com.stormsignal.app.ui.theme.WarnAmberGlow
import com.stormsignal.app.ui.theme.withNeonGlow

@Composable
fun DashboardScreen(
    state: StormUiState,
    episodes: List<RadarEpisode>,
    onRefreshAll: () -> Unit,
    onOpenSymbol: (String) -> Unit,
    onGoToRadar: () -> Unit,
    onGoToTracking: () -> Unit,
    onGoToLab: () -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Cyber-Carbon Neon Hero Banner (Explicitly pure analysis — NO AutoPilot!)
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                border = BorderStroke(
                    width = 1.3.dp,
                    brush = Brush.linearGradient(
                        listOf(NeonCyan.copy(alpha = 0.85f), NeonPurple.copy(alpha = 0.72f), NeonEmerald.copy(alpha = 0.75f))
                    )
                ),
                color = Color.Transparent
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.linearGradient(
                                listOf(Color(0xFF0E294D), Color(0xFF18143A), Color(0xFF0A2B2C))
                            )
                        )
                        .padding(16.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(11.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.app_name),
                                    style = MaterialTheme.typography.headlineSmall.withNeonGlow(NeonCyan, blurRadius = 20f, alpha = 0.72f),
                                    color = StormTextPrimary
                                )
                                Text(
                                    text = stringResource(R.string.app_subtitle),
                                    style = MaterialTheme.typography.bodySmall.withNeonGlow(NeonCyan, blurRadius = 8f, alpha = 0.45f),
                                    color = NeonCyan
                                )
                            }
                            IconButton(
                                onClick = onRefreshAll,
                                modifier = Modifier.testTag("dashboard_refresh_button")
                            ) {
                                if (state.isGlanceLoading) {
                                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = NeonCyan)
                                } else {
                                    Icon(Icons.Rounded.Refresh, contentDescription = stringResource(R.string.action_refresh), tint = NeonCyan)
                                }
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = BullEmeraldSoft.copy(alpha = 0.72f),
                            border = BorderStroke(1.dp, NeonEmerald.copy(alpha = 0.60f))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(Icons.Rounded.VerifiedUser, contentDescription = null, tint = NeonEmerald, modifier = Modifier.size(16.dp))
                                Text(
                                    text = stringResource(R.string.badge_no_autopilot),
                                    style = MaterialTheme.typography.labelMedium.withNeonGlow(NeonEmerald, 8f, 0.45f),
                                    color = NeonEmerald
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = { onOpenSymbol(state.selectedSymbol) },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("dashboard_open_analyze"),
                                colors = ButtonDefaults.buttonColors(containerColor = NeonCyan, contentColor = Color(0xFF040914))
                            ) {
                                Icon(Icons.Rounded.AutoGraph, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("تحلیل زنده", style = MaterialTheme.typography.labelLarge)
                            }
                            OutlinedButton(
                                onClick = onGoToRadar,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("dashboard_open_radar"),
                                border = BorderStroke(1.2.dp, NeonEmerald.copy(alpha = 0.65f))
                            ) {
                                Icon(Icons.Rounded.Radar, contentDescription = null, tint = NeonEmerald, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("رادار طوفان", color = NeonEmerald, style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }
                }
            }
        }

        // Market Glance (BTC, ETH, GOLD, SILVER, ICP)
        item {
            SectionHeader(
                title = stringResource(R.string.section_market_glance),
                subtitle = "جدا‌سازی دقیق نقره (XAGUSD) از طلا (PAXG/XAUUSD)"
            )
            Spacer(Modifier.height(6.dp))
            if (state.glanceAssets.isEmpty() && state.isGlanceLoading) {
                Box(modifier = Modifier.fillMaxWidth().height(90.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = AccentCyan)
                }
            } else {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(state.glanceAssets, key = { it.key }) { asset ->
                        GlanceAssetCard(asset = asset, onClick = { onOpenSymbol(asset.symbol) })
                    }
                }
            }
        }

        // Global Market Trend & Breadth Pulse Card
        state.marketTrend?.let { mt ->
            if (mt.totalCoinsEvaluated > 0) {
                item {
                    val mtCol = directionColor(mt.direction)
                    SectionHeader(
                        title = "نبض و روند کل بازار کریپتو",
                        subtitle = "ارزیابی زنده ${mt.totalCoinsEvaluated} ارز فعال بازار + چرخش نقدینگی آلت‌کوین‌ها"
                    )
                    Spacer(Modifier.height(4.dp))
                    StormCard(
                        borderColor = mtCol.copy(alpha = 0.5f),
                        modifier = Modifier.testTag("dashboard_market_trend_card")
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        mt.regimeLabelFa,
                                        style = MaterialTheme.typography.titleMedium.withNeonGlow(mtCol, 14f, 0.55f),
                                        color = mtCol,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(mt.summaryFa, style = MaterialTheme.typography.bodySmall, color = StormTextSecondary)
                                }
                                DirectionPill(mt.direction, "${"%.0f".format(mt.score0To100)}/100")
                            }
                            ScoreProgressBar(
                                label = "قدرت روند کل بازار (سبز ${mt.advancingPct.toInt()}% · قرمز ${mt.decliningPct.toInt()}%)",
                                score0To100 = mt.score0To100,
                                color = mtCol,
                                trailingText = "${"%.0f".format(mt.score0To100)}%"
                            )
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                MetricBadge("سبز بازار", "${mt.advancingPct.toInt()}%", if (mt.advancingPct >= 50) BullEmeraldGlow else BearCrimsonGlow, Modifier.weight(1f))
                                MetricBadge("میانه ۲۴h", "${"%+.1f".format(mt.medianChange24hPct)}%", if (mt.medianChange24hPct >= 0) BullEmeraldGlow else BearCrimsonGlow, Modifier.weight(1f))
                                MetricBadge("برتری آلت", "${mt.altOutperformPct.toInt()}%", AccentCyan, Modifier.weight(1f))
                                MetricBadge("جهش ±۵٪", "${mt.strongMoversUp}/${mt.strongMoversDown}", if (mt.strongMoversUp >= mt.strongMoversDown) BullEmeraldGlow else BearCrimsonGlow, Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }

        // Active Symbol Snapshot Card
        state.analysis?.let { a ->
            item {
                val vCol = verdictColor(a.consensus.verdict)
                SectionHeader(
                    title = "آخرین تحلیل سه‌مغز (${a.canonicalSymbol})",
                    subtitle = "تایم‌فریم ${a.interval} · منبع ${a.source}"
                )
                Spacer(Modifier.height(4.dp))
                StormCard(
                    borderColor = vCol.copy(alpha = 0.45f),
                    modifier = Modifier
                        .clickable { onOpenSymbol(a.canonicalSymbol) }
                        .testTag("dashboard_active_analysis_card")
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    a.consensus.verdict.labelFa,
                                    style = MaterialTheme.typography.titleMedium.withNeonGlow(vCol, 14f, 0.60f),
                                    color = vCol
                                )
                                Text(
                                    TechnicalBrainEngine.formatSmartPrice(a.price),
                                    style = MonoLargeStyle.withNeonGlow(NeonCyan, 10f, 0.40f),
                                    color = StormTextPrimary
                                )
                            }
                            DirectionPill(a.consensus.direction, "درجه ${a.consensus.signalGrade}")
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            NeonColorPill(
                                text = "${a.contract.closedBarsCount} کندل بسته",
                                color = if (a.contract.insufficientData) BearCrimsonGlow else BullEmeraldGlow
                            )
                            NeonColorPill(
                                text = a.consensus.calibrationStatusFa,
                                color = if (a.consensus.isProbabilityCalibrated) NeonCyan else WarnAmberGlow
                            )
                        }
                        Text(a.consensus.summaryFa, style = MaterialTheme.typography.bodySmall, color = StormTextSecondary)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            MetricBadge("امتیاز اجماع", "${"%.1f".format(a.consensus.unifiedScore0To100)}", vCol, Modifier.weight(1f))
                            MetricBadge("اطمینان", "${"%.0f".format(a.consensus.confidence0To100)}%", AccentCyan, Modifier.weight(1f))
                            MetricBadge("گیت کیفیت", "${"%.1f".format(a.genesis.qualityGateScore0To10)}/10", BullEmerald, Modifier.weight(1f))
                            MetricBadge(
                                if (a.tradePlan.evIsHeuristic) "EV تخمینی*" else "EV خالص",
                                "${"%+.2f".format(a.tradePlan.evNetPct)}%",
                                if (a.tradePlan.evNetPct > 0) BullEmerald else WarnAmber,
                                Modifier.weight(1f)
                            )
                        }
                        a.forecast?.let { fc ->
                            CompactCarbonForecastStrip(forecast = fc)
                        }
                    }
                }
            }
        }

        // Top Radar Picks
        item {
            SectionHeader(
                title = stringResource(R.string.section_top_picks),
                subtitle = "فقط فرصت‌های هم‌جهت با ساختار تکنیکال و تاریخی",
                trailing = {
                    Text(
                        text = "مشاهده همه",
                        color = AccentCyan,
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clickable { onGoToRadar() }
                            .padding(6.dp)
                    )
                }
            )
            Spacer(Modifier.height(4.dp))
            val picks = state.radarScan?.candidates?.filter { it.direction != SignalDirection.NEUTRAL }?.take(4).orEmpty()
            if (state.isRadarScanning && picks.isEmpty()) {
                StormCard {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = AccentCyan)
                        Text("در حال اسکن زنده بازار و بررسی هم‌راستایی سه‌مغز...", style = MaterialTheme.typography.bodySmall, color = StormTextSecondary)
                    }
                }
            } else if (picks.isEmpty()) {
                StormCard {
                    Text(
                        text = "در حال حاضر فرصت پرقدرت و هم‌جهتی روی رادار شناسایی نشده است (فیلتر ضد سیگنال اشتباه فعال است).",
                        style = MaterialTheme.typography.bodySmall,
                        color = StormTextSecondary,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            } else {
                NeonTableContainer(accentColor = NeonEmerald) {
                    NeonTableHeader(
                        columns = listOf("نماد و دلیل شکار" to 1.9f, "دسته و رتبه" to 1.0f, "امتیاز / ۲۴h" to 0.9f),
                        accentColor = NeonEmerald
                    )
                    picks.forEachIndexed { idx, c ->
                        val cCol = if (c.direction == SignalDirection.LONG) NeonEmerald else NeonMagenta
                        NeonTableRow(
                            index = idx,
                            accentColor = cCol,
                            modifier = Modifier
                                .clickable { onOpenSymbol(c.symbol) }
                                .testTag("dashboard_pick_${c.symbol}")
                        ) {
                            Column(modifier = Modifier.weight(1.9f)) {
                                Text(
                                    c.symbol,
                                    style = MaterialTheme.typography.titleSmall.withNeonGlow(cCol, 7f, 0.40f),
                                    color = StormTextPrimary,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    c.reasonFa,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = StormTextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Column(
                                modifier = Modifier.weight(1.0f),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                NeonColorPill(text = "رتبه ${c.huntGrade}", color = if (c.huntGrade == "S") NeonGold else NeonCyan)
                                Text(c.bucket.labelFa, style = MaterialTheme.typography.labelSmall, color = cCol, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Column(modifier = Modifier.weight(0.9f), horizontalAlignment = Alignment.End) {
                                Text(
                                    "${"%.0f".format(c.unifiedScore)}%",
                                    style = MonoNumberStyle.copy(fontSize = 13.sp).withNeonGlow(cCol, 8f, 0.50f),
                                    color = cCol,
                                    textAlign = TextAlign.End
                                )
                                Text(
                                    "${"%+.1f".format(c.change24hPct)}%",
                                    style = MonoNumberStyle.copy(fontSize = 10.5.sp),
                                    color = if (c.change24hPct >= 0) NeonEmerald else BearCrimsonGlow
                                )
                            }
                        }
                        if (idx < picks.lastIndex) HorizontalDivider(color = StormBorder.copy(alpha = 0.35f))
                    }
                }
            }
        }

        // Live Introduced-Coins Tracking Summary
        item {
            val openCount = episodes.count { it.outcome == "OPEN" }
            val hitCount = episodes.count { it.outcome == "HIT" }
            val avgRet = episodes.mapNotNull { it.realizedReturnPct }.let {
                if (it.isEmpty()) 0.0 else it.average()
            }
            StormCard(
                borderColor = AccentCyan.copy(alpha = 0.4f),
                modifier = Modifier
                    .clickable { onGoToTracking() }
                    .testTag("dashboard_tracking_card")
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("پیگیری زنده ارزهای معرفی‌شده", style = MaterialTheme.typography.titleSmall, color = StormTextPrimary)
                        Text("مشاهده جزئیات ←", style = MaterialTheme.typography.labelMedium, color = AccentCyan)
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MetricBadge("کل ثبت‌شده", "${episodes.size}", AccentCyan, Modifier.weight(1f))
                        MetricBadge("در جریان", "$openCount", WarnAmber, Modifier.weight(1f))
                        MetricBadge("تارگت (HIT)", "$hitCount", BullEmeraldGlow, Modifier.weight(1f))
                        MetricBadge("میانگین سود", "${"%+.1f".format(avgRet)}%", if (avgRet >= 0) BullEmeraldGlow else BearCrimsonGlow, Modifier.weight(1f))
                    }
                }
            }
        }

        // 6-Exchange Failover Network Health
        item {
            SectionHeader(
                title = stringResource(R.string.section_exchange_health),
                subtitle = "جایگزینی خودکار بین صرافی‌های عمومی بدون نیاز به API Key"
            )
            Spacer(Modifier.height(4.dp))
            StormCard {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    state.exchangeHealth.chunked(3).forEach { row ->
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            row.forEach { ex ->
                                Row(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(StormSurfaceElevated)
                                        .padding(horizontal = 8.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(if (ex.healthy) BullEmerald else BearCrimson)
                                    )
                                    Column {
                                        Text(ex.name, style = MaterialTheme.typography.labelSmall, color = StormTextPrimary, maxLines = 1)
                                        Text(
                                            if (ex.latencyMs > 0) "${ex.latencyMs}ms" else if (ex.healthy) "آماده" else "خطا",
                                            style = MonoNumberStyle.copy(fontSize = 10.sp),
                                            color = StormTextMuted
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Model Calibration & Training Status Card
        item {
            StormCard(
                modifier = Modifier
                    .clickable { onGoToLab() }
                    .testTag("dashboard_models_card")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(AccentCyanSoft),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.Psychology, contentDescription = null, tint = AccentCyan)
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text("کالیبراسیون مدل‌های تاریخی و رادار", style = MaterialTheme.typography.titleSmall, color = StormTextPrimary)
                        val validHistCount = com.stormsignal.app.domain.engine.HistoricalBrainEngine.SUPPORTED_TIMEFRAMES.count { tf ->
                            com.stormsignal.app.domain.engine.HistoricalBrainEngine.isValidatedForTimeframe(state.historicalModelFor(tf), tf)
                        }
                        Text(
                            "تاریخی: $validHistCount/5 تایم‌فریم معتبر · رادار: ${state.radarModel.version} (${state.radarModel.metrics.validationStatus})",
                            style = MaterialTheme.typography.bodySmall,
                            color = StormTextSecondary,
                            maxLines = 2
                        )
                    }
                    Icon(Icons.Rounded.Bolt, contentDescription = null, tint = WarnAmber)
                }
            }
        }

        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun GlanceAssetCard(
    asset: GlanceAsset,
    onClick: () -> Unit
) {
    val chgColor = if (asset.change24hPct >= 0.0) NeonEmerald else NeonMagenta
    Surface(
        modifier = Modifier
            .width(146.dp)
            .clickable(onClick = onClick)
            .testTag("glance_card_${asset.key}"),
        shape = RoundedCornerShape(16.dp),
        color = Color.Transparent,
        border = BorderStroke(1.1.dp, chgColor.copy(alpha = 0.45f))
    ) {
        Column(
            modifier = Modifier
                .background(
                    Brush.verticalGradient(
                        listOf(chgColor.copy(alpha = 0.12f), StormSurface.copy(alpha = 0.94f))
                    )
                )
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(asset.labelFa, style = MaterialTheme.typography.labelMedium, color = StormTextSecondary, maxLines = 1)
                Text(asset.source, style = MaterialTheme.typography.labelSmall, color = NeonCyan, maxLines = 1)
            }
            Text(
                text = if (asset.isLive && asset.price > 0.0) "$${TechnicalBrainEngine.formatSmartPrice(asset.price)}" else "آفلاین",
                style = MonoNumberStyle.copy(fontSize = 15.sp).withNeonGlow(NeonCyan, 7f, 0.32f),
                color = StormTextPrimary,
                maxLines = 1
            )
            Text(
                text = if (asset.isLive) "${"%+.2f".format(asset.change24hPct)}%" else "---",
                style = MonoNumberStyle.copy(fontSize = 12.sp).withNeonGlow(chgColor, 8f, 0.50f),
                color = chgColor
            )
            if (asset.isProxyInstrument) {
                NeonColorPill(
                    text = asset.proxyAssetLabel.ifBlank { "Proxy" },
                    color = NeonGold
                )
            }
        }
    }
}

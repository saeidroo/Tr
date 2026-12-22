package com.stormsignal.app.ui.screens

import android.content.res.Configuration
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoGraph
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.stormsignal.app.R
import com.stormsignal.app.domain.alerts.OpportunityAlertPolicy
import com.stormsignal.app.domain.engine.HistoricalBrainEngine
import com.stormsignal.app.domain.engine.TechnicalBrainEngine
import com.stormsignal.app.domain.model.GlanceAsset
import com.stormsignal.app.domain.model.RadarEpisode
import com.stormsignal.app.domain.model.SignalDirection
import com.stormsignal.app.ui.StormUiState
import com.stormsignal.app.ui.components.AssetInitialsAvatar
import com.stormsignal.app.ui.components.ConfidenceProgressRing
import com.stormsignal.app.ui.components.LifecycleStageBadge
import com.stormsignal.app.ui.components.MetricBadge
import com.stormsignal.app.ui.components.ModernEmptyStateCard
import com.stormsignal.app.ui.components.RadarSkeletonCard
import com.stormsignal.app.ui.components.ScoreProgressBar
import com.stormsignal.app.ui.components.SectionHeader
import com.stormsignal.app.ui.components.StormCard
import com.stormsignal.app.ui.components.semanticDirectionColor
import com.stormsignal.app.ui.components.semanticDirectionIcon
import com.stormsignal.app.ui.components.verdictColor
import com.stormsignal.app.ui.theme.MonoLargeStyle
import com.stormsignal.app.ui.theme.MonoNumberStyle
import com.stormsignal.app.ui.theme.StormSignalTheme
import com.stormsignal.app.ui.theme.StormTheme

@Composable
fun DashboardScreen(
    state: StormUiState,
    episodes: List<RadarEpisode>,
    isProMode: Boolean = false,
    onRefreshAll: () -> Unit,
    onOpenSymbol: (String) -> Unit,
    onGoToRadar: () -> Unit,
    onGoToTracking: () -> Unit,
    onGoToLab: () -> Unit
) {
    val c = StormTheme.colors
    var showExtraDetails by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("dashboard_lazy_column"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            com.stormsignal.app.ui.components.RiskWarningBanner()
        }
        // Matte Institutional Hero Summary Card (Pure Analysis — NO AutoPilot)
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = c.bullSoft,
                                border = BorderStroke(1.dp, c.bull.copy(alpha = 0.25f))
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        Icons.Rounded.VerifiedUser,
                                        contentDescription = null,
                                        tint = c.bullOnSoft,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = stringResource(R.string.badge_no_autopilot),
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                        color = c.bullOnSoft,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            Text(
                                text = stringResource(R.string.app_subtitle),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(
                            onClick = onRefreshAll,
                            modifier = Modifier.testTag("dashboard_refresh_button")
                        ) {
                            if (state.isGlanceLoading) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.dp,
                                    color = c.info
                                )
                            } else {
                                Icon(
                                    Icons.Rounded.Refresh,
                                    contentDescription = stringResource(R.string.action_refresh),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = { onOpenSymbol(state.selectedSymbol) },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("dashboard_open_analyze")
                        ) {
                            Icon(Icons.Rounded.AutoGraph, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("تحلیل زنده", style = MaterialTheme.typography.labelLarge, maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = onGoToRadar,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("dashboard_open_radar"),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                        ) {
                            Icon(Icons.Rounded.Radar, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("رادار طوفان", style = MaterialTheme.typography.labelLarge, maxLines = 1)
                        }
                    }
                }
            }
        }

        // Market Glance Row
        item {
            SectionHeader(
                title = stringResource(R.string.section_market_glance),
                subtitle = "نمای سریع قیمت و تغییر ۲۴ ساعته"
            )
            Spacer(Modifier.height(6.dp))
            if (state.glanceAssets.isEmpty() && state.isGlanceLoading) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(92.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = c.info)
                }
            } else {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(state.glanceAssets, key = { it.key }) { asset ->
                        GlanceAssetCard(asset = asset, onClick = { onOpenSymbol(asset.symbol) })
                    }
                }
            }
        }

        // Active Symbol Simplified Snapshot
        state.analysis?.let { a ->
            item {
                val vCol = verdictColor(a.consensus.verdict)
                val dirColor = semanticDirectionColor(a.consensus.direction)
                val dirIcon = semanticDirectionIcon(a.consensus.direction)
                SectionHeader(
                    title = "خلاصه تحلیل (${a.canonicalSymbol})",
                    subtitle = "تایم‌فریم ${a.interval}"
                )
                Spacer(Modifier.height(6.dp))
                StormCard(
                    modifier = Modifier
                        .clickable { onOpenSymbol(a.canonicalSymbol) }
                        .testTag("dashboard_active_analysis_card")
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                AssetInitialsAvatar(symbol = a.canonicalSymbol, direction = a.consensus.direction)
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(dirIcon, contentDescription = null, tint = dirColor, modifier = Modifier.size(16.dp))
                                        Text(
                                            text = a.consensus.verdict.labelFa,
                                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                            color = vCol,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Text(
                                        text = "$${TechnicalBrainEngine.formatSmartPrice(a.price)}",
                                        style = MonoLargeStyle.copy(fontSize = 20.sp),
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                            ConfidenceProgressRing(
                                score0To100 = a.consensus.confidence0To100,
                                direction = a.consensus.direction,
                                size = 50.dp
                            )
                        }

                        Text(
                            text = a.consensus.summaryFa,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )

                        if (isProMode) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                MetricBadge("امتیاز اجماع", "${"%.1f".format(a.consensus.unifiedScore0To100)}", vCol, Modifier.weight(1f))
                                MetricBadge("کندل بسته", "${a.contract.closedBarsCount}", if (a.contract.insufficientData) c.bear else c.bull, Modifier.weight(1f))
                                MetricBadge(
                                    if (a.tradePlan.evIsHeuristic) "EV تخمینی*" else "EV خالص",
                                    "${"%+.2f".format(a.tradePlan.evNetPct)}%",
                                    if (a.tradePlan.evNetPct > 0) c.bull else c.warn,
                                    Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Top Radar Picks (Clean list of cards, max 4)
        item {
            SectionHeader(
                title = stringResource(R.string.section_top_picks),
                subtitle = "فرصت‌های برتر شناسایی‌شده",
                trailing = {
                    Text(
                        text = "مشاهده همه",
                        color = c.info,
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clickable { onGoToRadar() }
                            .padding(horizontal = 8.dp, vertical = 6.dp)
                    )
                }
            )
            Spacer(Modifier.height(6.dp))
            val picks = state.radarScan?.candidates
                ?.filter { it.direction != SignalDirection.NEUTRAL }
                ?.take(4)
                .orEmpty()
            if (state.isRadarScanning && picks.isEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    RadarSkeletonCard()
                    RadarSkeletonCard()
                }
            } else if (picks.isEmpty()) {
                ModernEmptyStateCard(
                    title = "هنوز فرصتی روی رادار ثبت نشده",
                    subtitle = "برای شناسایی فرصت‌های تازه، اسکن کامل بازار را اجرا کنید.",
                    actionLabel = "رفتن به رادار",
                    onAction = onGoToRadar
                )
            } else {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        picks.forEachIndexed { idx, pick ->
                            val dirColor = semanticDirectionColor(pick.direction)
                            val dirIcon = semanticDirectionIcon(pick.direction)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onOpenSymbol(pick.symbol) }
                                    .padding(horizontal = 16.dp, vertical = 12.dp)
                                    .testTag("dashboard_pick_${pick.symbol}"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                AssetInitialsAvatar(symbol = pick.baseAsset.ifBlank { pick.symbol }, direction = pick.direction, size = 40.dp)
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(
                                            text = pick.symbol,
                                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1
                                        )
                                        Icon(dirIcon, contentDescription = null, tint = dirColor, modifier = Modifier.size(14.dp))
                                        Text(
                                            text = OpportunityAlertPolicy.directionLabelFa(pick.direction),
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                            color = dirColor
                                        )
                                    }
                                    LifecycleStageBadge(lifecycle = pick.lifecycle)
                                }
                                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = "${"%.0f".format(pick.unifiedScore)}",
                                        style = MonoNumberStyle.copy(fontSize = 15.sp, fontWeight = FontWeight.Bold),
                                        color = dirColor
                                    )
                                    Text(
                                        text = "${"%+.1f".format(pick.change24hPct)}%",
                                        style = MonoNumberStyle.copy(fontSize = 11.sp),
                                        color = if (pick.change24hPct >= 0) c.bull else c.bear
                                    )
                                }
                            }
                            if (idx < picks.lastIndex) {
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            }
                        }
                    }
                }
            }
        }

        // Global Market Trend Pulse
        state.marketTrend?.let { mt ->
            if (mt.totalCoinsEvaluated > 0) {
                item {
                    val mtCol = semanticDirectionColor(mt.direction)
                    StormCard(modifier = Modifier.testTag("dashboard_market_trend_card")) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "نبض کل بازار: ${mt.regimeLabelFa}",
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                        color = mtCol
                                    )
                                    Text(
                                        text = mt.summaryFa,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Text(
                                    text = "${"%.0f".format(mt.score0To100)}/100",
                                    style = MonoNumberStyle.copy(fontSize = 14.sp, fontWeight = FontWeight.Bold),
                                    color = mtCol
                                )
                            }
                            ScoreProgressBar(
                                label = "قدرت روند (سبز ${mt.advancingPct.toInt()}% · قرمز ${mt.decliningPct.toInt()}%)",
                                score0To100 = mt.score0To100,
                                color = mtCol,
                                trailingText = "${"%.0f".format(mt.score0To100)}%"
                            )
                        }
                    }
                }
            }
        }

        // Live Tracking Summary
        item {
            val openCount = episodes.count { it.outcome == "OPEN" }
            val hitCount = episodes.count { it.outcome == "HIT" }
            StormCard(
                modifier = Modifier
                    .clickable { onGoToTracking() }
                    .testTag("dashboard_tracking_card")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "پیگیری ارزهای معرفی‌شده",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "کل ${episodes.size} · باز $openCount · موفق $hitCount",
                            style = MonoNumberStyle.copy(fontSize = 12.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text(
                        text = "مشاهده ←",
                        style = MaterialTheme.typography.labelLarge,
                        color = c.info
                    )
                }
            }
        }

        // Progressive Disclosure for Exchange Health & Model Calibration
        if (!isProMode) {
            item {
                OutlinedButton(
                    onClick = { showExtraDetails = !showExtraDetails },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("dashboard_toggle_details"),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Icon(
                        if (showExtraDetails) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(if (showExtraDetails) "پنهان‌کردن جزئیات سیستم" else stringResource(R.string.action_details))
                }
            }
        }

        item {
            AnimatedVisibility(visible = isProMode || showExtraDetails) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    // 6-Exchange Failover Network Health
                    StormCard {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.section_exchange_health),
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            state.exchangeHealth.chunked(3).forEach { row ->
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    row.forEach { ex ->
                                        Row(
                                            modifier = Modifier
                                                .weight(1f)
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(MaterialTheme.colorScheme.surfaceContainer)
                                                .padding(horizontal = 8.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(8.dp)
                                                    .clip(CircleShape)
                                                    .background(if (ex.healthy) c.bull else c.bear)
                                            )
                                            Column {
                                                Text(ex.name, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface, maxLines = 1)
                                                Text(
                                                    if (ex.latencyMs > 0) "${ex.latencyMs}ms" else if (ex.healthy) "آماده" else "خطا",
                                                    style = MonoNumberStyle.copy(fontSize = 10.sp),
                                                    color = c.textMuted
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Model Calibration Card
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
                                    .background(c.infoSoft),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Rounded.Psychology, contentDescription = null, tint = c.infoOnSoft)
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    "کالیبراسیون مدل‌های تاریخی و رادار",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                val validHistCount = HistoricalBrainEngine.SUPPORTED_TIMEFRAMES.count { tf ->
                                    HistoricalBrainEngine.isValidatedForTimeframe(state.historicalModelFor(tf), tf)
                                }
                                Text(
                                    "تاریخی: $validHistCount/5 تایم‌فریم معتبر · رادار: ${state.radarModel.metrics.validationStatus}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2
                                )
                            }
                            Icon(Icons.Rounded.Bolt, contentDescription = null, tint = c.warn)
                        }
                    }
                }
            }
        }

        // Neutral disclaimer footer
        item {
            Text(
                text = stringResource(R.string.alert_disclaimer),
                style = MaterialTheme.typography.labelSmall,
                color = c.textMuted,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
        }
    }
}

@Composable
private fun GlanceAssetCard(
    asset: GlanceAsset,
    onClick: () -> Unit
) {
    val c = StormTheme.colors
    val chgColor = if (asset.change24hPct >= 0.0) c.bull else c.bear
    Surface(
        modifier = Modifier
            .width(142.dp)
            .clickable(onClick = onClick)
            .testTag("glance_card_${asset.key}"),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = asset.labelFa,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = if (asset.isLive && asset.price > 0.0) "$${TechnicalBrainEngine.formatSmartPrice(asset.price)}" else "آفلاین",
                style = MonoNumberStyle.copy(fontSize = 15.sp, fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )
            Text(
                text = if (asset.isLive) "${"%+.2f".format(asset.change24hPct)}%" else "---",
                style = MonoNumberStyle.copy(fontSize = 12.sp, fontWeight = FontWeight.Bold),
                color = chgColor,
                maxLines = 1
            )
        }
    }
}

@Preview(name = "Dashboard Dark RTL", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES, widthDp = 360)
@Composable
private fun PreviewDashboardDark() {
    StormSignalTheme(darkTheme = true) {
        DashboardScreen(
            state = StormUiState(
                glanceAssets = listOf(
                    GlanceAsset("btc", "بیت‌کوین", "BTCUSDT", 92450.0, 2.35, "BINANCE", true),
                    GlanceAsset("eth", "اتریوم", "ETHUSDT", 3420.0, -1.12, "OKX", true)
                )
            ),
            episodes = emptyList(),
            isProMode = false,
            onRefreshAll = {},
            onOpenSymbol = {},
            onGoToRadar = {},
            onGoToTracking = {},
            onGoToLab = {}
        )
    }
}

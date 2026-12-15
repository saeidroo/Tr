package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.domain.engine.TechnicalBrainEngine
import com.example.domain.model.MarketTicker
import com.example.domain.model.RadarBucket
import com.example.domain.model.RadarCandidate
import com.example.domain.model.SignalDirection
import com.example.ui.StormUiState
import com.example.ui.components.DirectionPill
import com.example.ui.components.MetricBadge
import com.example.ui.components.SectionHeader
import com.example.ui.components.StormCard
import com.example.ui.components.StormRadarCanvas
import com.example.ui.theme.AccentCyan
import com.example.ui.theme.AccentCyanSoft
import com.example.ui.theme.BearCrimson
import com.example.ui.theme.BearCrimsonGlow
import com.example.ui.theme.BullEmerald
import com.example.ui.theme.BullEmeraldGlow
import com.example.ui.theme.MonoNumberStyle
import com.example.ui.theme.StormBorder
import com.example.ui.theme.StormTextMuted
import com.example.ui.theme.StormTextPrimary
import com.example.ui.theme.StormTextSecondary
import com.example.ui.theme.WarnAmber

@Composable
fun RadarScreen(
    state: StormUiState,
    onRunScan: () -> Unit,
    onSelectSymbol: (String) -> Unit
) {
    var selectedFilter by remember { mutableStateOf("ALL") }
    val filters = remember {
        listOf(
            "ALL" to "همه سیگنال‌ها",
            "PUMP" to "جرقه و پیش‌پامپ",
            "DUMP" to "پیش‌دامپ و دامپ",
            "GAINERS" to "بیشترین رشد ۲۴h",
            "LOSERS" to "بیشترین افت ۲۴h",
            "NEW" to "ارزهای نوظهور و فعال"
        )
    }

    val scan = state.radarScan
    val candidates = scan?.candidates.orEmpty()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            SectionHeader(
                title = "رادار طوفان و دیده‌بان فرصت‌ها",
                subtitle = "فیلتر هم‌راستایی جهت رادار با تکنیکال و تاریخی (بدون تناقض پامپ/شورت)",
                trailing = {
                    Button(
                        onClick = onRunScan,
                        enabled = !state.isRadarScanning,
                        modifier = Modifier.testTag("radar_scan_button"),
                        colors = ButtonDefaults.buttonColors(containerColor = AccentCyan, contentColor = Color(0xFF070B14))
                    ) {
                        if (state.isRadarScanning) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = Color(0xFF070B14))
                        } else {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        }
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.action_scan_radar), style = MaterialTheme.typography.labelMedium)
                    }
                }
            )
        }

        // Animated Radar Scope Canvas
        item {
            StormRadarCanvas(candidates = candidates)
        }

        // Summary counters
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MetricBadge("اسکن کل بازار", "${scan?.totalTickersScanned ?: 0}", AccentCyan, Modifier.weight(1f))
                MetricBadge("جرقه/پامپ", "${candidates.count { it.direction == SignalDirection.LONG }}", BullEmeraldGlow, Modifier.weight(1f))
                MetricBadge("هشدار دامپ", "${candidates.count { it.direction == SignalDirection.SHORT }}", BearCrimsonGlow, Modifier.weight(1f))
            }
        }

        // Filter Chips
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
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

        state.radarError?.let { err ->
            item {
                StormCard(borderColor = BearCrimson) {
                    Text(err, style = MaterialTheme.typography.bodySmall, color = BearCrimsonGlow, modifier = Modifier.padding(14.dp))
                }
            }
        }

        when (selectedFilter) {
            "GAINERS" -> {
                val list = scan?.topGainers.orEmpty()
                items(list, key = { "g_${it.symbol}" }) { t ->
                    TickerRowCard(ticker = t, onClick = { onSelectSymbol(t.symbol) })
                }
            }
            "LOSERS" -> {
                val list = scan?.topLosers.orEmpty()
                items(list, key = { "l_${it.symbol}" }) { t ->
                    TickerRowCard(ticker = t, onClick = { onSelectSymbol(t.symbol) })
                }
            }
            "NEW" -> {
                val list = scan?.newListings.orEmpty()
                items(list, key = { "n_${it.symbol}" }) { t ->
                    TickerRowCard(ticker = t, badgeText = "نوظهور / پرنوسان", onClick = { onSelectSymbol(t.symbol) })
                }
            }
            else -> {
                val filtered = when (selectedFilter) {
                    "PUMP" -> candidates.filter { it.direction == SignalDirection.LONG }
                    "DUMP" -> candidates.filter { it.direction == SignalDirection.SHORT }
                    else -> candidates
                }
                if (filtered.isEmpty() && !state.isRadarScanning) {
                    item {
                        StormCard {
                            Box(modifier = Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Icon(Icons.Rounded.Radar, contentDescription = null, tint = StormTextMuted)
                                    Text("موردی در این دسته یافت نشد. دکمه اسکن زنده رادار را لمس کنید.", style = MaterialTheme.typography.bodySmall, color = StormTextSecondary)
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
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(candidate.symbol, style = MaterialTheme.typography.titleMedium, color = StormTextPrimary, fontWeight = FontWeight.Bold)
                    DirectionPill(candidate.direction, candidate.bucket.labelFa)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text("$${TechnicalBrainEngine.formatSmartPrice(candidate.price)}", style = MonoNumberStyle, color = StormTextPrimary)
                    Text(
                        "${"%+.2f".format(candidate.change24hPct)}%",
                        style = MonoNumberStyle.copy(fontSize = 11.sp),
                        color = if (candidate.change24hPct >= 0) BullEmeraldGlow else BearCrimsonGlow
                    )
                }
            }

            Text(candidate.reasonFa, style = MaterialTheme.typography.bodySmall, color = StormTextSecondary)

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                MetricBadge("شانس پامپ", "${"%.0f".format(candidate.pumpScore)}%", BullEmeraldGlow, Modifier.weight(1f))
                MetricBadge("شانس دامپ", "${"%.0f".format(candidate.dumpScore)}%", BearCrimsonGlow, Modifier.weight(1f))
                MetricBadge("RVOL", "${"%.1f".format(candidate.rvol)}x", AccentCyan, Modifier.weight(1f))
                MetricBadge("RSI", "${"%.0f".format(candidate.rsi14)}", if (candidate.squeezeOn) WarnAmber else StormTextPrimary, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun TickerRowCard(
    ticker: MarketTicker,
    badgeText: String? = null,
    onClick: () -> Unit
) {
    val chgCol = if (ticker.change24hPct >= 0) BullEmeraldGlow else BearCrimsonGlow
    StormCard(
        modifier = Modifier
            .clickable(onClick = onClick)
            .testTag("ticker_item_${ticker.symbol}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(ticker.symbol, style = MaterialTheme.typography.titleSmall, color = StormTextPrimary)
                    if (badgeText != null) {
                        Surface(shape = RoundedCornerShape(6.dp), color = AccentCyanSoft, border = BorderStroke(1.dp, AccentCyan.copy(alpha = 0.4f))) {
                            Text(badgeText, style = MaterialTheme.typography.labelSmall, color = AccentCyan, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
                        }
                    }
                }
                Text("حجم ۲۴h: $${"%.1f".format(ticker.quoteVolume24h / 1e6)}M · ${ticker.source}", style = MaterialTheme.typography.bodySmall, color = StormTextSecondary)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text("$${TechnicalBrainEngine.formatSmartPrice(ticker.price)}", style = MonoNumberStyle, color = StormTextPrimary)
                Text("${"%+.2f".format(ticker.change24hPct)}%", style = MonoNumberStyle.copy(fontSize = 12.sp), color = chgCol)
            }
        }
    }
}

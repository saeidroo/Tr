package com.stormsignal.app.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.stormsignal.app.domain.engine.TechnicalBrainEngine
import com.stormsignal.app.domain.model.RadarCandidate
import com.stormsignal.app.domain.model.SignalDirection
import com.stormsignal.app.domain.model.SignalVerdict
import com.stormsignal.app.domain.model.UnifiedAnalysisResult
import com.stormsignal.app.ui.theme.AccentCyan
import com.stormsignal.app.ui.theme.AccentCyanSoft
import com.stormsignal.app.ui.theme.AccentIndigo
import com.stormsignal.app.ui.theme.BearCrimson
import com.stormsignal.app.ui.theme.BearCrimsonGlow
import com.stormsignal.app.ui.theme.BearCrimsonSoft
import com.stormsignal.app.ui.theme.BullEmerald
import com.stormsignal.app.ui.theme.BullEmeraldGlow
import com.stormsignal.app.ui.theme.BullEmeraldSoft
import com.stormsignal.app.ui.theme.ChartEma20
import com.stormsignal.app.ui.theme.ChartEma50
import com.stormsignal.app.ui.theme.ChartGrid
import com.stormsignal.app.ui.theme.ChartVwap
import com.stormsignal.app.ui.theme.MonoNumberStyle
import com.stormsignal.app.ui.theme.NeonCardGradEnd
import com.stormsignal.app.ui.theme.NeonCardGradStart
import com.stormsignal.app.ui.theme.NeonCyan
import com.stormsignal.app.ui.theme.NeonEmerald
import com.stormsignal.app.ui.theme.NeonGold
import com.stormsignal.app.ui.theme.NeonMagenta
import com.stormsignal.app.ui.theme.NeonPurple
import com.stormsignal.app.ui.theme.StormBgAuroraMid
import com.stormsignal.app.ui.theme.StormBgAuroraTop
import com.stormsignal.app.ui.theme.StormBgDeep
import com.stormsignal.app.ui.theme.StormBorder
import com.stormsignal.app.ui.theme.StormSurface
import com.stormsignal.app.ui.theme.StormSurfaceElevated
import com.stormsignal.app.ui.theme.StormTextMuted
import com.stormsignal.app.ui.theme.StormTextPrimary
import com.stormsignal.app.ui.theme.StormTextSecondary
import com.stormsignal.app.ui.theme.TableHeaderBg
import com.stormsignal.app.ui.theme.TableRowAltBg
import com.stormsignal.app.ui.theme.WarnAmber
import com.stormsignal.app.ui.theme.WarnAmberGlow
import com.stormsignal.app.ui.theme.WarnAmberSoft
import com.stormsignal.app.ui.theme.withNeonGlow
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

fun directionColor(dir: SignalDirection): Color = when (dir) {
    SignalDirection.LONG -> BullEmerald
    SignalDirection.SHORT -> BearCrimson
    SignalDirection.NEUTRAL -> WarnAmber
}

fun verdictColor(v: SignalVerdict): Color = when (v) {
    SignalVerdict.STRONG_BUY, SignalVerdict.BUY -> BullEmerald
    SignalVerdict.STRONG_SELL, SignalVerdict.SELL -> BearCrimson
    SignalVerdict.WAIT -> WarnAmber
}

/**
 * Rich Cyber-Carbon Cosmic Neon Backdrop with layered aurora orbs & subtle perspective grid.
 */
@Composable
fun StormNeonBackdrop(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(StormBgAuroraTop, StormBgAuroraMid, StormBgDeep)
                )
            )
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height

            // Top-right Cyan aurora orb
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        NeonCyan.copy(alpha = 0.14f),
                        AccentIndigo.copy(alpha = 0.05f),
                        Color.Transparent
                    ),
                    center = Offset(w * 0.86f, h * 0.08f),
                    radius = w * 0.78f
                ),
                radius = w * 0.78f,
                center = Offset(w * 0.86f, h * 0.08f)
            )

            // Mid-left Violet/Magenta aurora orb
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        NeonPurple.copy(alpha = 0.13f),
                        NeonMagenta.copy(alpha = 0.04f),
                        Color.Transparent
                    ),
                    center = Offset(w * 0.10f, h * 0.42f),
                    radius = w * 0.72f
                ),
                radius = w * 0.72f,
                center = Offset(w * 0.10f, h * 0.42f)
            )

            // Bottom-right Emerald aurora orb
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        NeonEmerald.copy(alpha = 0.10f),
                        NeonCyan.copy(alpha = 0.03f),
                        Color.Transparent
                    ),
                    center = Offset(w * 0.82f, h * 0.88f),
                    radius = w * 0.70f
                ),
                radius = w * 0.70f,
                center = Offset(w * 0.82f, h * 0.88f)
            )

            // Ultra-subtle Cyber-Carbon coordinate grid
            val step = 52.dp.toPx()
            val gridColor = NeonCyan.copy(alpha = 0.032f)
            var gx = step
            while (gx < w) {
                drawLine(gridColor, Offset(gx, 0f), Offset(gx, h), strokeWidth = 1f)
                gx += step
            }
            var gy = step
            while (gy < h) {
                drawLine(gridColor, Offset(0f, gy), Offset(w, gy), strokeWidth = 1f)
                gy += step
            }
        }
        content()
    }
}

@Composable
fun StormCard(
    modifier: Modifier = Modifier,
    borderColor: Color = StormBorder,
    containerColor: Color = StormSurface,
    content: @Composable () -> Unit
) {
    val isDefaultSurface = containerColor == StormSurface
    val cardShape = RoundedCornerShape(18.dp)
    val borderBrush = Brush.linearGradient(
        colors = listOf(
            borderColor.copy(alpha = 0.90f),
            if (borderColor == StormBorder) NeonCyan.copy(alpha = 0.28f) else borderColor.copy(alpha = 0.42f),
            borderColor.copy(alpha = 0.65f)
        )
    )
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = cardShape,
        colors = CardDefaults.cardColors(
            containerColor = if (isDefaultSurface) Color.Transparent else containerColor.copy(alpha = 0.94f)
        ),
        border = BorderStroke(1.1.dp, borderBrush),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        if (isDefaultSurface) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                NeonCardGradStart.copy(alpha = 0.90f),
                                NeonCardGradEnd.copy(alpha = 0.94f)
                            )
                        )
                    )
            ) {
                content()
            }
        } else {
            content()
        }
    }
}

@Composable
fun SectionHeader(
    title: String,
    subtitle: String? = null,
    accentColor: Color = NeonCyan,
    trailing: (@Composable () -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .height(if (subtitle.isNullOrBlank()) 20.dp else 32.dp)
                    .clip(RoundedCornerShape(99.dp))
                    .background(
                        Brush.verticalGradient(
                            listOf(accentColor, NeonPurple)
                        )
                    )
            )
            Spacer(Modifier.width(9.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.withNeonGlow(accentColor, blurRadius = 11f, alpha = 0.42f),
                    color = StormTextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = StormTextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
        if (trailing != null) {
            Spacer(Modifier.width(8.dp))
            trailing()
        }
    }
}

@Composable
fun DirectionPill(
    direction: SignalDirection,
    textOverride: String? = null
) {
    val (bg, fg) = when (direction) {
        SignalDirection.LONG -> BullEmeraldSoft to BullEmeraldGlow
        SignalDirection.SHORT -> BearCrimsonSoft to BearCrimsonGlow
        SignalDirection.NEUTRAL -> WarnAmberSoft to WarnAmberGlow
    }
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = bg.copy(alpha = 0.85f),
        border = BorderStroke(1.1.dp, fg.copy(alpha = 0.65f))
    ) {
        Text(
            text = textOverride ?: direction.labelFa,
            color = fg,
            style = MaterialTheme.typography.labelMedium.withNeonGlow(fg, blurRadius = 9f, alpha = 0.55f),
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 4.dp),
            maxLines = 1
        )
    }
}

@Composable
fun NeonColorPill(
    text: String,
    color: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(999.dp),
        color = color.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, color.copy(alpha = 0.52f))
    ) {
        Text(
            text = text,
            color = color,
            style = MaterialTheme.typography.labelSmall.withNeonGlow(color, blurRadius = 7f, alpha = 0.45f),
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun MetricBadge(
    label: String,
    value: String,
    valueColor: Color = StormTextPrimary,
    modifier: Modifier = Modifier
) {
    val glowCol = if (valueColor == StormTextPrimary) NeonCyan else valueColor
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(13.dp))
            .background(
                Brush.verticalGradient(
                    listOf(
                        glowCol.copy(alpha = 0.10f),
                        StormSurfaceElevated.copy(alpha = 0.92f)
                    )
                )
            )
            .border(
                width = 1.dp,
                color = glowCol.copy(alpha = 0.28f),
                shape = RoundedCornerShape(13.dp)
            )
            .padding(horizontal = 10.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = StormTextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(3.dp))
        Text(
            text = value,
            style = MonoNumberStyle.copy(fontSize = 13.sp).withNeonGlow(glowCol, blurRadius = 9f, alpha = 0.45f),
            color = valueColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun ScoreProgressBar(
    label: String,
    score0To100: Double,
    color: Color,
    trailingText: String
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(label, style = MaterialTheme.typography.bodySmall, color = StormTextSecondary)
            Text(
                trailingText,
                style = MonoNumberStyle.copy(fontSize = 12.sp).withNeonGlow(color, blurRadius = 8f, alpha = 0.50f),
                color = color
            )
        }
        Spacer(Modifier.height(5.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(8.5.dp)
                .clip(RoundedCornerShape(99.dp))
                .background(StormSurfaceElevated)
                .border(0.8.dp, color.copy(alpha = 0.24f), RoundedCornerShape(99.dp))
        ) {
            val frac = (score0To100 / 100.0).coerceIn(0.03, 1.0).toFloat()
            Box(
                modifier = Modifier
                    .fillMaxWidth(frac)
                    .height(8.5.dp)
                    .clip(RoundedCornerShape(99.dp))
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(
                                color.copy(alpha = 0.65f),
                                color,
                                color.copy(alpha = 0.95f)
                            )
                        )
                    )
            )
        }
    }
}

/**
 * Colorful Glassmorphic Neon Data Table Container with luminous border & header/row primitives.
 */
@Composable
fun NeonTableContainer(
    modifier: Modifier = Modifier,
    accentColor: Color = NeonCyan,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(StormBgDeep.copy(alpha = 0.68f))
            .border(
                width = 1.dp,
                brush = Brush.linearGradient(
                    listOf(
                        accentColor.copy(alpha = 0.55f),
                        NeonPurple.copy(alpha = 0.35f),
                        accentColor.copy(alpha = 0.28f)
                    )
                ),
                shape = RoundedCornerShape(14.dp)
            )
    ) {
        content()
    }
}

@Composable
fun NeonTableHeader(
    columns: List<Pair<String, Float>>,
    accentColor: Color = NeonCyan
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                Brush.horizontalGradient(
                    listOf(
                        TableHeaderBg,
                        accentColor.copy(alpha = 0.16f),
                        TableHeaderBg
                    )
                )
            )
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        columns.forEachIndexed { idx, (label, weight) ->
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold)
                    .withNeonGlow(accentColor, blurRadius = 6f, alpha = 0.38f),
                color = accentColor,
                textAlign = when {
                    idx == 0 -> TextAlign.Start
                    idx == columns.lastIndex -> TextAlign.End
                    else -> TextAlign.Center
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(weight)
            )
        }
    }
}

@Composable
fun NeonTableRow(
    index: Int,
    accentColor: Color,
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit
) {
    val rowBg = if (index % 2 == 0) {
        accentColor.copy(alpha = 0.055f)
    } else {
        TableRowAltBg.copy(alpha = 0.88f)
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(rowBg)
            .padding(horizontal = 8.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .width(3.dp)
                .height(22.dp)
                .clip(RoundedCornerShape(99.dp))
                .background(accentColor.copy(alpha = 0.88f))
        )
        Spacer(Modifier.width(7.dp))
        content()
    }
}

/**
 * Interactive Institutional Neon Candlestick Chart with EMA20/50, VWAP, Ichimoku Kumo Cloud,
 * Order Blocks, FVGs, POC, SL/TP, and a Glowing 12-Step Dashed Future Price Projection Curve.
 */
@Composable
fun StormCandlestickChart(
    analysis: UnifiedAnalysisResult,
    modifier: Modifier = Modifier
) {
    var visibleCount by remember { mutableIntStateOf(65) }
    var showEma by remember { mutableStateOf(true) }
    var showIchimoku by remember { mutableStateOf(true) }
    var showSmc by remember { mutableStateOf(true) }
    var showPlan by remember { mutableStateOf(true) }
    var showProjection by remember { mutableStateOf(true) }

    val bars = analysis.bars
    val tech = analysis.technical
    val plan = analysis.tradePlan

    val projectionPoints = remember(analysis.canonicalSymbol, analysis.interval, analysis.analyzedAtMs, showProjection) {
        if (showProjection) TechnicalBrainEngine.buildFutureProjection(tech, analysis.consensus, plan, 12, analysis.forecast)
        else emptyList()
    }
    val projColor = when (analysis.consensus.direction) {
        SignalDirection.LONG -> NeonEmerald
        SignalDirection.SHORT -> NeonMagenta
        SignalDirection.NEUTRAL -> NeonGold
    }

    StormCard(
        modifier = modifier,
        borderColor = NeonCyan.copy(alpha = 0.45f)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(projColor)
                    )
                    Spacer(Modifier.width(7.dp))
                    Text(
                        text = "${analysis.canonicalSymbol} · ${analysis.interval} (${analysis.source})",
                        style = MaterialTheme.typography.titleSmall.withNeonGlow(NeonCyan, blurRadius = 8f, alpha = 0.40f),
                        color = StormTextPrimary
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf(40, 65, 110).forEach { cnt ->
                        FilterChip(
                            selected = visibleCount == cnt,
                            onClick = { visibleCount = cnt },
                            label = { Text("$cnt", style = MaterialTheme.typography.labelSmall) },
                            modifier = Modifier.testTag("chart_zoom_$cnt"),
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = AccentCyanSoft,
                                selectedLabelColor = NeonCyan
                            )
                        )
                    }
                }
            }

            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                item {
                    FilterChip(
                        selected = showProjection,
                        onClick = { showProjection = !showProjection },
                        label = { Text("مسیر آینده (نئون)", style = MaterialTheme.typography.labelSmall) },
                        modifier = Modifier.testTag("toggle_projection_overlay"),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = AccentCyanSoft,
                            selectedLabelColor = NeonCyan
                        )
                    )
                }
                item {
                    FilterChip(
                        selected = showIchimoku,
                        onClick = { showIchimoku = !showIchimoku },
                        label = { Text("ابر ایچیموکو", style = MaterialTheme.typography.labelSmall) },
                        modifier = Modifier.testTag("toggle_ichimoku_overlay"),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = BullEmeraldSoft.copy(alpha = 0.72f),
                            selectedLabelColor = NeonEmerald
                        )
                    )
                }
                item {
                    FilterChip(
                        selected = showEma,
                        onClick = { showEma = !showEma },
                        label = { Text("EMA / VWAP", style = MaterialTheme.typography.labelSmall) },
                        modifier = Modifier.testTag("toggle_ema_overlay"),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = NeonPurple.copy(alpha = 0.24f),
                            selectedLabelColor = NeonPurple
                        )
                    )
                }
                item {
                    FilterChip(
                        selected = showSmc,
                        onClick = { showSmc = !showSmc },
                        label = { Text("SMC OB/FVG", style = MaterialTheme.typography.labelSmall) },
                        modifier = Modifier.testTag("toggle_smc_overlay"),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = WarnAmberSoft.copy(alpha = 0.72f),
                            selectedLabelColor = NeonGold
                        )
                    )
                }
                item {
                    FilterChip(
                        selected = showPlan,
                        onClick = { showPlan = !showPlan },
                        label = { Text("SL / TP", style = MaterialTheme.typography.labelSmall) },
                        modifier = Modifier.testTag("toggle_plan_overlay"),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = BearCrimsonSoft.copy(alpha = 0.72f),
                            selectedLabelColor = BearCrimsonGlow
                        )
                    )
                }
            }

            // Compact non-overlapping Neon Forecast Summary Strip above Canvas
            if (showProjection && projectionPoints.size >= 2) {
                val endPt = projectionPoints.last()
                val startPrice = projectionPoints.first().price.coerceAtLeast(1e-9)
                val deltaPct = ((endPt.price - startPrice) / startPrice) * 100.0
                val lowPct = ((endPt.lowerBand - startPrice) / startPrice) * 100.0
                val highPct = ((endPt.upperBand - startPrice) / startPrice) * 100.0
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    shape = RoundedCornerShape(11.dp),
                    color = projColor.copy(alpha = 0.10f),
                    border = BorderStroke(1.dp, projColor.copy(alpha = 0.55f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "مسیر خط‌چین ۱۲ کندل آینده:",
                            style = MaterialTheme.typography.labelSmall,
                            color = StormTextSecondary
                        )
                        Text(
                            text = "${TechnicalBrainEngine.formatSmartPrice(endPt.price)} (${"%+.1f".format(deltaPct)}%) · بازه ${"%+.1f".format(lowPct)}..${"%+.1f".format(highPct)}%",
                            style = MonoNumberStyle.copy(fontSize = 11.sp).withNeonGlow(projColor, blurRadius = 8f, alpha = 0.55f),
                            color = projColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Spacer(Modifier.height(7.dp))

            val slice = remember(bars, visibleCount) {
                bars.takeLast(min(visibleCount, bars.size))
            }
            val startIdx = (bars.size - slice.size).coerceAtLeast(0)

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(276.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(
                        Brush.radialGradient(
                            colors = listOf(Color(0xFF0A1630), Color(0xFF050A18), Color(0xFF030610))
                        )
                    )
                    .border(
                        width = 1.dp,
                        color = NeonCyan.copy(alpha = 0.24f),
                        shape = RoundedCornerShape(14.dp)
                    )
                    .padding(horizontal = 6.dp, vertical = 10.dp)
            ) {
                if (slice.size >= 5) {
                    var minP = slice.minOf { it.low }
                    var maxP = slice.maxOf { it.high }
                    if (showPlan && plan.side != SignalDirection.NEUTRAL) {
                        minP = min(minP, min(plan.sl, plan.tp1))
                        maxP = max(maxP, max(plan.sl, plan.tp1))
                    }
                    if (showProjection && projectionPoints.isNotEmpty()) {
                        minP = min(minP, projectionPoints.minOf { it.lowerBand })
                        maxP = max(maxP, projectionPoints.maxOf { it.upperBand })
                    }
                    val pad = (maxP - minP).coerceAtLeast(1e-6) * 0.08
                    val loP = minP - pad
                    val hiP = maxP + pad
                    val span = (hiP - loP).coerceAtLeast(1e-9)

                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val w = size.width
                        val h = size.height
                        val chartH = h * 0.80f
                        val volTop = h * 0.84f
                        val volH = h * 0.15f

                        val hasProj = showProjection && projectionPoints.size >= 2
                        val histW = if (hasProj) w * 0.78f else w

                        fun yOf(price: Double): Float {
                            return (chartH * (1.0 - ((price - loP) / span))).toFloat().coerceIn(0f, chartH)
                        }

                        // Horizontal & subtle vertical cyber-grid lines
                        for (g in 0..4) {
                            val y = chartH * (g / 4f)
                            drawLine(ChartGrid.copy(alpha = 0.65f), Offset(0f, y), Offset(w, y), strokeWidth = 1f)
                        }
                        for (vg in 1..4) {
                            val x = histW * (vg / 5f)
                            drawLine(ChartGrid.copy(alpha = 0.32f), Offset(x, 0f), Offset(x, chartH), strokeWidth = 0.9f)
                        }

                        // Subtle neon-tinted future forecast zone + NOW dashed divider
                        if (hasProj) {
                            drawRect(
                                brush = Brush.horizontalGradient(
                                    colors = listOf(projColor.copy(alpha = 0.09f), projColor.copy(alpha = 0.02f)),
                                    startX = histW,
                                    endX = w
                                ),
                                topLeft = Offset(histW, 0f),
                                size = Size(w - histW, chartH)
                            )
                            drawLine(
                                color = NeonCyan.copy(alpha = 0.45f),
                                start = Offset(histW, 0f),
                                end = Offset(histW, chartH),
                                strokeWidth = 1.4f,
                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f))
                            )
                        }

                        // SMC Order Blocks & FVGs across full width (including future zone)
                        if (showSmc) {
                            tech.orderBlocks.filter { !it.mitigated }.forEach { ob ->
                                val yTop = yOf(ob.high)
                                val yBot = yOf(ob.low)
                                val col = if (ob.isBullish) NeonEmerald.copy(alpha = 0.14f) else NeonMagenta.copy(alpha = 0.14f)
                                drawRect(col, Offset(0f, min(yTop, yBot)), Size(w, max(4f, kotlin.math.abs(yBot - yTop))))
                            }
                            tech.fvgs.filter { !it.filled }.forEach { fvg ->
                                val yTop = yOf(fvg.top)
                                val yBot = yOf(fvg.bottom)
                                val col = if (fvg.isBullish) NeonCyan.copy(alpha = 0.11f) else NeonGold.copy(alpha = 0.11f)
                                drawRect(col, Offset(0f, min(yTop, yBot)), Size(w, max(3f, kotlin.math.abs(yBot - yTop))))
                            }
                            val yPoc = yOf(tech.poc)
                            drawLine(
                                color = NeonGold.copy(alpha = 0.65f),
                                start = Offset(0f, yPoc),
                                end = Offset(w, yPoc),
                                strokeWidth = 1.6f,
                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f))
                            )
                        }

                        // Trade Plan SL / Entry / TP1 / TP2 with subtle glow
                        if (showPlan && plan.side != SignalDirection.NEUTRAL) {
                            val dash = PathEffect.dashPathEffect(floatArrayOf(10f, 6f))
                            val ySl = yOf(plan.sl)
                            val yEn = yOf(plan.entry)
                            val yTp1 = yOf(plan.tp1)
                            drawLine(BearCrimson.copy(alpha = 0.25f), Offset(0f, ySl), Offset(w, ySl), strokeWidth = 5f)
                            drawLine(BearCrimsonGlow, Offset(0f, ySl), Offset(w, ySl), strokeWidth = 2f, pathEffect = dash)
                            drawLine(NeonCyan.copy(alpha = 0.22f), Offset(0f, yEn), Offset(w, yEn), strokeWidth = 4f)
                            drawLine(NeonCyan, Offset(0f, yEn), Offset(w, yEn), strokeWidth = 1.6f)
                            drawLine(NeonEmerald.copy(alpha = 0.24f), Offset(0f, yTp1), Offset(w, yTp1), strokeWidth = 5f)
                            drawLine(NeonEmerald, Offset(0f, yTp1), Offset(w, yTp1), strokeWidth = 2f, pathEffect = dash)
                            if (plan.tp2 in loP..hiP) {
                                drawLine(BullEmeraldGlow.copy(alpha = 0.72f), Offset(0f, yOf(plan.tp2)), Offset(w, yOf(plan.tp2)), strokeWidth = 1.5f, pathEffect = dash)
                            }
                        }

                        // Candlesticks & Neon Gradient Volume bars inside histW
                        val stepX = histW / slice.size.toFloat()
                        val bodyW = (stepX * 0.66f).coerceIn(2.2f, 11.5f)
                        val maxVol = slice.maxOf { it.volume }.coerceAtLeast(1e-9)

                        slice.forEachIndexed { i, bar ->
                            val cx = i * stepX + stepX * 0.5f
                            val col = if (bar.isBull) BullEmerald else BearCrimson
                            val glowCol = if (bar.isBull) NeonEmerald else NeonMagenta

                            val yOpen = yOf(bar.open)
                            val yClose = yOf(bar.close)
                            val top = min(yOpen, yClose)
                            val bh = max(2.2f, kotlin.math.abs(yClose - yOpen))

                            // Soft neon halo for strong volume impulse candles
                            if (bar.volume > maxVol * 0.58) {
                                drawRoundRect(
                                    color = glowCol.copy(alpha = 0.22f),
                                    topLeft = Offset(cx - bodyW * 0.85f, top - 2f),
                                    size = Size(bodyW * 1.7f, bh + 4f),
                                    cornerRadius = CornerRadius(4f, 4f)
                                )
                            }

                            drawLine(glowCol.copy(alpha = 0.90f), Offset(cx, yOf(bar.high)), Offset(cx, yOf(bar.low)), strokeWidth = 1.55f)
                            drawRoundRect(
                                brush = Brush.verticalGradient(
                                    colors = listOf(glowCol, col),
                                    startY = top,
                                    endY = top + bh
                                ),
                                topLeft = Offset(cx - bodyW * 0.5f, top),
                                size = Size(bodyW, bh),
                                cornerRadius = CornerRadius(1.8f, 1.8f)
                            )

                            val vh = ((bar.volume / maxVol) * volH).toFloat().coerceAtLeast(1.8f)
                            val vTop = volTop + volH - vh
                            drawRect(
                                brush = Brush.verticalGradient(
                                    colors = listOf(glowCol.copy(alpha = 0.58f), col.copy(alpha = 0.14f)),
                                    startY = vTop,
                                    endY = volTop + volH
                                ),
                                topLeft = Offset(cx - bodyW * 0.5f, vTop),
                                size = Size(bodyW, vh)
                            )
                        }

                        // Ichimoku Kumo Cloud (Luminous Span A / Span B shaded polygon) + Tenkan / Kijun lines
                        if (showIchimoku && tech.ichimoku.valid && tech.ichimoku.spanASeries.isNotEmpty() && tech.ichimoku.spanBSeries.isNotEmpty()) {
                            val sA = tech.ichimoku.spanASeries
                            val sB = tech.ichimoku.spanBSeries
                            for (i in 0 until slice.lastIndex) {
                                val g0 = (startIdx + i).coerceAtMost(sA.lastIndex)
                                val g1 = (startIdx + i + 1).coerceAtMost(sA.lastIndex)
                                val a0 = sA[g0]
                                val a1 = sA[g1]
                                val b0 = sB[g0]
                                val b1 = sB[g1]
                                if (!a0.isFinite() || !a1.isFinite() || !b0.isFinite() || !b1.isFinite()) continue
                                val x0 = i * stepX + stepX * 0.5f
                                val x1 = (i + 1) * stepX + stepX * 0.5f
                                val bullCloud = a0 + a1 >= b0 + b1
                                val cloudCol = if (bullCloud) NeonEmerald.copy(alpha = 0.15f) else NeonMagenta.copy(alpha = 0.15f)
                                val quad = Path().apply {
                                    moveTo(x0, yOf(a0))
                                    lineTo(x1, yOf(a1))
                                    lineTo(x1, yOf(b1))
                                    lineTo(x0, yOf(b0))
                                    close()
                                }
                                drawPath(quad, color = cloudCol)
                            }

                            fun drawIchiLine(series: List<Double>, color: Color, width: Float) {
                                if (series.isEmpty()) return
                                val path = Path()
                                var started = false
                                for (i in slice.indices) {
                                    val gIdx = (startIdx + i).coerceAtMost(series.lastIndex)
                                    val v = series[gIdx]
                                    if (!v.isFinite()) {
                                        started = false
                                        continue
                                    }
                                    val x = i * stepX + stepX * 0.5f
                                    val y = yOf(v)
                                    if (!started) {
                                        path.moveTo(x, y); started = true
                                    } else {
                                        path.lineTo(x, y)
                                    }
                                }
                                drawPath(path, color = color, style = Stroke(width = width, cap = StrokeCap.Round))
                            }
                            drawIchiLine(tech.ichimoku.tenkanSeries, NeonCyan.copy(alpha = 0.80f), 1.6f)
                            drawIchiLine(tech.ichimoku.kijunSeries, NeonGold.copy(alpha = 0.88f), 1.9f)
                        }

                        // EMA20, EMA50, VWAP luminous smooth paths inside histW
                        if (showEma) {
                            fun drawSeries(series: List<Double>, color: Color, width: Float) {
                                if (series.isEmpty()) return
                                val path = Path()
                                var started = false
                                for (i in slice.indices) {
                                    val globalIdx = (startIdx + i).coerceAtMost(series.lastIndex)
                                    val x = i * stepX + stepX * 0.5f
                                    val y = yOf(series[globalIdx])
                                    if (!started) {
                                        path.moveTo(x, y); started = true
                                    } else {
                                        path.lineTo(x, y)
                                    }
                                }
                                drawPath(path, color = color.copy(alpha = 0.22f), style = Stroke(width = width + 3.2f, cap = StrokeCap.Round))
                                drawPath(path, color = color, style = Stroke(width = width, cap = StrokeCap.Round))
                            }
                            drawSeries(tech.ema20Series, ChartEma20, 2.2f)
                            drawSeries(tech.ema50Series, ChartEma50, 2.2f)
                            drawSeries(tech.vwapSeries, ChartVwap.copy(alpha = 0.85f), 1.6f)
                        }

                        // Glowing Neon Dashed Future Price Projection Curve + Confidence Envelope
                        if (hasProj) {
                            val startX = (slice.lastIndex * stepX) + stepX * 0.5f
                            val futureSpanW = (w - startX - 8f).coerceAtLeast(16f)
                            val totalSteps = (projectionPoints.size - 1).coerceAtLeast(1)

                            fun xOfStep(idx: Int): Float =
                                startX + (idx.toFloat() / totalSteps.toFloat()) * futureSpanW

                            // Shaded neon ATR confidence band polygon
                            val bandPath = Path().apply {
                                moveTo(xOfStep(0), yOf(projectionPoints[0].upperBand))
                                for (k in 1 until projectionPoints.size) {
                                    lineTo(xOfStep(k), yOf(projectionPoints[k].upperBand))
                                }
                                for (k in projectionPoints.lastIndex downTo 0) {
                                    lineTo(xOfStep(k), yOf(projectionPoints[k].lowerBand))
                                }
                                close()
                            }
                            drawPath(
                                path = bandPath,
                                brush = Brush.horizontalGradient(
                                    colors = listOf(projColor.copy(alpha = 0.22f), projColor.copy(alpha = 0.08f)),
                                    startX = startX,
                                    endX = w
                                )
                            )

                            val upperEnvPath = Path().apply {
                                moveTo(xOfStep(0), yOf(projectionPoints[0].upperBand))
                                for (k in 1 until projectionPoints.size) {
                                    lineTo(xOfStep(k), yOf(projectionPoints[k].upperBand))
                                }
                            }
                            val lowerEnvPath = Path().apply {
                                moveTo(xOfStep(0), yOf(projectionPoints[0].lowerBand))
                                for (k in 1 until projectionPoints.size) {
                                    lineTo(xOfStep(k), yOf(projectionPoints[k].lowerBand))
                                }
                            }
                            val envDash = PathEffect.dashPathEffect(floatArrayOf(5f, 5f), 0f)
                            drawPath(upperEnvPath, color = projColor.copy(alpha = 0.50f), style = Stroke(width = 1.4f, pathEffect = envDash))
                            drawPath(lowerEnvPath, color = projColor.copy(alpha = 0.50f), style = Stroke(width = 1.4f, pathEffect = envDash))

                            // Bold Glowing Neon Dashed Future Trajectory Line
                            val projPath = Path().apply {
                                moveTo(xOfStep(0), yOf(projectionPoints[0].price))
                                for (k in 1 until projectionPoints.size) {
                                    lineTo(xOfStep(k), yOf(projectionPoints[k].price))
                                }
                            }
                            // Soft wide neon aura underneath
                            drawPath(
                                path = projPath,
                                color = projColor.copy(alpha = 0.26f),
                                style = Stroke(width = 9.5f, cap = StrokeCap.Round)
                            )
                            // Crisp dashed neon core
                            drawPath(
                                path = projPath,
                                color = projColor,
                                style = Stroke(
                                    width = 3.5f,
                                    cap = StrokeCap.Round,
                                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(13f, 8f), 0f)
                                )
                            )

                            // Horizontal dotted guide at final projected target
                            val endPt = projectionPoints.last()
                            val endOffset = Offset(xOfStep(projectionPoints.lastIndex), yOf(endPt.price))
                            drawLine(
                                color = projColor.copy(alpha = 0.45f),
                                start = Offset(histW, endOffset.y),
                                end = Offset(w, endOffset.y),
                                strokeWidth = 1.2f,
                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 4f))
                            )

                            // Glowing waypoints + target halo node
                            for (k in 3 until projectionPoints.size step 3) {
                                val wp = Offset(xOfStep(k), yOf(projectionPoints[k].price))
                                drawCircle(projColor.copy(alpha = 0.28f), radius = 6.5f, center = wp)
                                drawCircle(projColor, radius = 3.2f, center = wp)
                            }
                            drawCircle(projColor.copy(alpha = 0.22f), radius = 14f, center = endOffset)
                            drawCircle(projColor.copy(alpha = 0.45f), radius = 8.5f, center = endOffset)
                            drawCircle(Color.White, radius = 4.2f, center = endOffset)
                        }
                    }

                    // Physical Left Price Axis Neon Pills (collision-free regardless of RTL/LTR)
                    Surface(
                        modifier = Modifier
                            .align(AbsoluteAlignment.TopLeft)
                            .padding(2.dp),
                        shape = RoundedCornerShape(6.dp),
                        color = StormBgDeep.copy(alpha = 0.80f),
                        border = BorderStroke(0.8.dp, NeonCyan.copy(alpha = 0.35f))
                    ) {
                        Text(
                            text = TechnicalBrainEngine.formatSmartPrice(hiP),
                            style = MonoNumberStyle.copy(fontSize = 9.5.sp),
                            color = NeonCyan,
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                        )
                    }
                    Surface(
                        modifier = Modifier
                            .align(AbsoluteAlignment.BottomLeft)
                            .padding(bottom = 36.dp, start = 2.dp),
                        shape = RoundedCornerShape(6.dp),
                        color = StormBgDeep.copy(alpha = 0.80f),
                        border = BorderStroke(0.8.dp, StormBorder.copy(alpha = 0.55f))
                    ) {
                        Text(
                            text = TechnicalBrainEngine.formatSmartPrice(loP),
                            style = MonoNumberStyle.copy(fontSize = 9.5.sp),
                            color = StormTextSecondary,
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                        )
                    }
                }
            }

            Spacer(Modifier.height(7.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                LegendDot("EMA20", ChartEma20)
                LegendDot("EMA50", ChartEma50)
                LegendDot("VWAP", ChartVwap)
                LegendDot("POC", NeonGold)
                LegendDot("مسیر آینده", projColor)
            }
        }
    }
}

@Composable
private fun LegendDot(label: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(7.5.dp)
                .clip(CircleShape)
                .background(color)
        )
        Spacer(Modifier.width(4.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = StormTextSecondary)
    }
}

/**
 * Animated Cyber-Neon Storm Radar Scope Canvas plotting live opportunities by score radius & direction.
 */
@Composable
fun StormRadarCanvas(
    candidates: List<RadarCandidate>,
    modifier: Modifier = Modifier
) {
    val transition = rememberInfiniteTransition(label = "radar_sweep")
    val sweepAngle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(4200, easing = LinearEasing), RepeatMode.Restart),
        label = "sweep"
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(216.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(
                Brush.radialGradient(
                    colors = listOf(Color(0xFF0E2547), Color(0xFF071124), StormBgDeep)
                )
            )
            .border(
                width = 1.dp,
                brush = Brush.linearGradient(listOf(NeonCyan.copy(alpha = 0.50f), NeonPurple.copy(alpha = 0.35f))),
                shape = RoundedCornerShape(18.dp)
            ),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize().padding(14.dp)) {
            val rMax = min(size.width, size.height) * 0.45f
            val center = Offset(size.width * 0.5f, size.height * 0.5f)

            for (k in 1..4) {
                drawCircle(
                    color = if (k == 4) NeonCyan.copy(alpha = 0.32f) else NeonCyan.copy(alpha = 0.16f),
                    radius = rMax * (k / 4f),
                    center = center,
                    style = Stroke(width = if (k == 4) 1.5f else 1.1f)
                )
            }
            drawLine(NeonCyan.copy(alpha = 0.16f), Offset(center.x - rMax, center.y), Offset(center.x + rMax, center.y), 1f)
            drawLine(NeonCyan.copy(alpha = 0.16f), Offset(center.x, center.y - rMax), Offset(center.x, center.y + rMax), 1f)

            // Sweeping neon cone trail
            drawArc(
                brush = Brush.radialGradient(
                    colors = listOf(NeonCyan.copy(alpha = 0.34f), NeonPurple.copy(alpha = 0.10f), Color.Transparent),
                    center = center,
                    radius = rMax
                ),
                startAngle = sweepAngle - 46f,
                sweepAngle = 46f,
                useCenter = true,
                topLeft = Offset(center.x - rMax, center.y - rMax),
                size = Size(rMax * 2f, rMax * 2f)
            )

            val rad = sweepAngle * (PI / 180.0)
            val beamEnd = Offset(
                center.x + (rMax * cos(rad)).toFloat(),
                center.y + (rMax * sin(rad)).toFloat()
            )
            drawLine(
                brush = Brush.linearGradient(listOf(NeonCyan.copy(alpha = 0.12f), NeonCyan), center, beamEnd),
                start = center,
                end = beamEnd,
                strokeWidth = 2.8f,
                cap = StrokeCap.Round
            )
            drawCircle(NeonCyan.copy(alpha = 0.35f), radius = 8f, center = center)
            drawCircle(Color.White, radius = 3f, center = center)

            candidates.take(24).forEachIndexed { idx, c ->
                val normDist = (1.0 - ((c.unifiedScore - 35.0) / 65.0).coerceIn(0.08, 0.94)).toFloat()
                val baseDeg = when (c.direction) {
                    SignalDirection.LONG -> -70.0 + ((idx * 37) % 140)
                    SignalDirection.SHORT -> 110.0 + ((idx * 37) % 140)
                    SignalDirection.NEUTRAL -> (idx * 53) % 360.0
                }
                val aRad = baseDeg * (PI / 180.0)
                val bx = center.x + (rMax * normDist * cos(aRad)).toFloat()
                val by = center.y + (rMax * normDist * sin(aRad)).toFloat()
                val col = when (c.direction) {
                    SignalDirection.LONG -> NeonEmerald
                    SignalDirection.SHORT -> NeonMagenta
                    SignalDirection.NEUTRAL -> NeonGold
                }
                drawCircle(col.copy(alpha = 0.24f), radius = 12f, center = Offset(bx, by))
                drawCircle(col, radius = 4.8f, center = Offset(bx, by))
                drawCircle(Color.White.copy(alpha = 0.85f), radius = 1.8f, center = Offset(bx, by))
            }
        }

        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            LegendDot("پامپ / خرید (${candidates.count { it.direction == SignalDirection.LONG }})", NeonEmerald)
            LegendDot("دامپ / فروش (${candidates.count { it.direction == SignalDirection.SHORT }})", NeonMagenta)
            LegendDot("تحت نظر (${candidates.count { it.direction == SignalDirection.NEUTRAL }})", NeonGold)
        }
    }
}

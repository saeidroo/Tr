package com.example.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.engine.TechnicalBrainEngine
import com.example.domain.model.RadarCandidate
import com.example.domain.model.SignalDirection
import com.example.domain.model.SignalVerdict
import com.example.domain.model.UnifiedAnalysisResult
import com.example.ui.theme.AccentCyan
import com.example.ui.theme.AccentCyanSoft
import com.example.ui.theme.BearCrimson
import com.example.ui.theme.BearCrimsonGlow
import com.example.ui.theme.BearCrimsonSoft
import com.example.ui.theme.BullEmerald
import com.example.ui.theme.BullEmeraldGlow
import com.example.ui.theme.BullEmeraldSoft
import com.example.ui.theme.ChartEma20
import com.example.ui.theme.ChartEma50
import com.example.ui.theme.ChartGrid
import com.example.ui.theme.ChartVwap
import com.example.ui.theme.MonoNumberStyle
import com.example.ui.theme.StormBgDeep
import com.example.ui.theme.StormBorder
import com.example.ui.theme.StormSurface
import com.example.ui.theme.StormSurfaceElevated
import com.example.ui.theme.StormTextMuted
import com.example.ui.theme.StormTextPrimary
import com.example.ui.theme.StormTextSecondary
import com.example.ui.theme.WarnAmber
import com.example.ui.theme.WarnAmberGlow
import com.example.ui.theme.WarnAmberSoft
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

@Composable
fun StormCard(
    modifier: Modifier = Modifier,
    borderColor: Color = StormBorder,
    containerColor: Color = StormSurface,
    content: @Composable () -> Unit
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = containerColor),
        border = BorderStroke(1.dp, borderColor),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        content()
    }
}

@Composable
fun SectionHeader(
    title: String,
    subtitle: String? = null,
    trailing: (@Composable () -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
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
        color = bg,
        border = BorderStroke(1.dp, fg.copy(alpha = 0.45f))
    ) {
        Text(
            text = textOverride ?: direction.labelFa,
            color = fg,
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            maxLines = 1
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
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(StormSurfaceElevated)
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
        Spacer(Modifier.height(2.dp))
        Text(
            text = value,
            style = MonoNumberStyle.copy(fontSize = 13.sp),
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
            Text(trailingText, style = MonoNumberStyle.copy(fontSize = 12.sp), color = color)
        }
        Spacer(Modifier.height(4.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(7.dp)
                .clip(RoundedCornerShape(99.dp))
                .background(StormSurfaceElevated)
        ) {
            val frac = (score0To100 / 100.0).coerceIn(0.03, 1.0).toFloat()
            Box(
                modifier = Modifier
                    .fillMaxWidth(frac)
                    .height(7.dp)
                    .clip(RoundedCornerShape(99.dp))
                    .background(color)
            )
        }
    }
}

/**
 * Interactive Institutional Candlestick Chart with EMA20/50, VWAP, Order Blocks, FVGs, POC, SL/TP,
 * and a 12-step Dashed Future Price Projection curve derived from the 3-Brain consensus.
 */
@Composable
fun StormCandlestickChart(
    analysis: UnifiedAnalysisResult,
    modifier: Modifier = Modifier
) {
    var visibleCount by remember { mutableIntStateOf(65) }
    var showEma by remember { mutableStateOf(true) }
    var showSmc by remember { mutableStateOf(true) }
    var showPlan by remember { mutableStateOf(true) }
    var showProjection by remember { mutableStateOf(true) }

    val bars = analysis.bars
    val tech = analysis.technical
    val plan = analysis.tradePlan

    val projectionPoints = remember(analysis.canonicalSymbol, analysis.interval, analysis.analyzedAtMs, showProjection) {
        if (showProjection) TechnicalBrainEngine.buildFutureProjection(tech, analysis.consensus, plan, 12)
        else emptyList()
    }
    val projColor = when (analysis.consensus.direction) {
        SignalDirection.LONG -> BullEmeraldGlow
        SignalDirection.SHORT -> BearCrimsonGlow
        SignalDirection.NEUTRAL -> WarnAmberGlow
    }

    StormCard(modifier = modifier) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${analysis.canonicalSymbol} · ${analysis.interval} (${analysis.source})",
                    style = MaterialTheme.typography.titleSmall,
                    color = StormTextPrimary
                )
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf(40, 65, 110).forEach { cnt ->
                        FilterChip(
                            selected = visibleCount == cnt,
                            onClick = { visibleCount = cnt },
                            label = { Text("$cnt", style = MaterialTheme.typography.labelSmall) },
                            modifier = Modifier.testTag("chart_zoom_$cnt"),
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = AccentCyanSoft,
                                selectedLabelColor = AccentCyan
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
                        label = { Text("مسیر آینده (خط‌چین)", style = MaterialTheme.typography.labelSmall) },
                        modifier = Modifier.testTag("toggle_projection_overlay"),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = AccentCyanSoft,
                            selectedLabelColor = AccentCyan
                        )
                    )
                }
                item {
                    FilterChip(
                        selected = showEma,
                        onClick = { showEma = !showEma },
                        label = { Text("EMA / VWAP", style = MaterialTheme.typography.labelSmall) },
                        modifier = Modifier.testTag("toggle_ema_overlay")
                    )
                }
                item {
                    FilterChip(
                        selected = showSmc,
                        onClick = { showSmc = !showSmc },
                        label = { Text("SMC OB/FVG", style = MaterialTheme.typography.labelSmall) },
                        modifier = Modifier.testTag("toggle_smc_overlay")
                    )
                }
                item {
                    FilterChip(
                        selected = showPlan,
                        onClick = { showPlan = !showPlan },
                        label = { Text("SL / TP", style = MaterialTheme.typography.labelSmall) },
                        modifier = Modifier.testTag("toggle_plan_overlay")
                    )
                }
            }

            // Compact non-overlapping Forecast Summary Strip above Canvas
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
                    shape = RoundedCornerShape(10.dp),
                    color = StormSurfaceElevated,
                    border = BorderStroke(1.dp, projColor.copy(alpha = 0.45f))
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
                            style = MonoNumberStyle.copy(fontSize = 11.sp),
                            color = projColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Spacer(Modifier.height(6.dp))

            val slice = remember(bars, visibleCount) {
                bars.takeLast(min(visibleCount, bars.size))
            }
            val startIdx = (bars.size - slice.size).coerceAtLeast(0)

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(265.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(StormBgDeep)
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

                        // Horizontal grid lines
                        for (g in 0..4) {
                            val y = chartH * (g / 4f)
                            drawLine(ChartGrid, Offset(0f, y), Offset(w, y), strokeWidth = 1f)
                        }

                        // Subtle shaded future forecast zone + NOW dashed divider
                        if (hasProj) {
                            drawRect(
                                color = projColor.copy(alpha = 0.05f),
                                topLeft = Offset(histW, 0f),
                                size = Size(w - histW, chartH)
                            )
                            drawLine(
                                color = StormTextMuted.copy(alpha = 0.45f),
                                start = Offset(histW, 0f),
                                end = Offset(histW, chartH),
                                strokeWidth = 1.4f,
                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f))
                            )
                        }

                        // SMC Order Blocks & FVGs across full width (including future zone!)
                        if (showSmc) {
                            tech.orderBlocks.filter { !it.mitigated }.forEach { ob ->
                                val yTop = yOf(ob.high)
                                val yBot = yOf(ob.low)
                                val col = if (ob.isBullish) BullEmerald.copy(alpha = 0.14f) else BearCrimson.copy(alpha = 0.14f)
                                drawRect(col, Offset(0f, min(yTop, yBot)), Size(w, max(4f, kotlin.math.abs(yBot - yTop))))
                            }
                            tech.fvgs.filter { !it.filled }.forEach { fvg ->
                                val yTop = yOf(fvg.top)
                                val yBot = yOf(fvg.bottom)
                                val col = if (fvg.isBullish) AccentCyan.copy(alpha = 0.10f) else WarnAmber.copy(alpha = 0.10f)
                                drawRect(col, Offset(0f, min(yTop, yBot)), Size(w, max(3f, kotlin.math.abs(yBot - yTop))))
                            }
                            val yPoc = yOf(tech.poc)
                            drawLine(
                                color = WarnAmber.copy(alpha = 0.55f),
                                start = Offset(0f, yPoc),
                                end = Offset(w, yPoc),
                                strokeWidth = 1.5f,
                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f))
                            )
                        }

                        // Trade Plan SL / Entry / TP1 / TP2
                        if (showPlan && plan.side != SignalDirection.NEUTRAL) {
                            val dash = PathEffect.dashPathEffect(floatArrayOf(10f, 6f))
                            drawLine(BearCrimson, Offset(0f, yOf(plan.sl)), Offset(w, yOf(plan.sl)), strokeWidth = 2f, pathEffect = dash)
                            drawLine(AccentCyan, Offset(0f, yOf(plan.entry)), Offset(w, yOf(plan.entry)), strokeWidth = 1.6f)
                            drawLine(BullEmerald, Offset(0f, yOf(plan.tp1)), Offset(w, yOf(plan.tp1)), strokeWidth = 2f, pathEffect = dash)
                            if (plan.tp2 in loP..hiP) {
                                drawLine(BullEmeraldGlow.copy(alpha = 0.7f), Offset(0f, yOf(plan.tp2)), Offset(w, yOf(plan.tp2)), strokeWidth = 1.5f, pathEffect = dash)
                            }
                        }

                        // Candlesticks & Volume bars inside histW
                        val stepX = histW / slice.size.toFloat()
                        val bodyW = (stepX * 0.64f).coerceIn(2f, 11f)
                        val maxVol = slice.maxOf { it.volume }.coerceAtLeast(1e-9)

                        slice.forEachIndexed { i, bar ->
                            val cx = i * stepX + stepX * 0.5f
                            val col = if (bar.isBull) BullEmerald else BearCrimson

                            drawLine(col, Offset(cx, yOf(bar.high)), Offset(cx, yOf(bar.low)), strokeWidth = 1.5f)
                            val yOpen = yOf(bar.open)
                            val yClose = yOf(bar.close)
                            val top = min(yOpen, yClose)
                            val bh = max(2f, kotlin.math.abs(yClose - yOpen))
                            drawRect(col, Offset(cx - bodyW * 0.5f, top), Size(bodyW, bh))

                            val vh = ((bar.volume / maxVol) * volH).toFloat().coerceAtLeast(1.5f)
                            drawRect(
                                col.copy(alpha = 0.35f),
                                Offset(cx - bodyW * 0.5f, volTop + volH - vh),
                                Size(bodyW, vh)
                            )
                        }

                        // EMA20, EMA50, VWAP smooth paths inside histW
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
                                drawPath(path, color = color, style = Stroke(width = width))
                            }
                            drawSeries(tech.ema20Series, ChartEma20, 2.2f)
                            drawSeries(tech.ema50Series, ChartEma50, 2.2f)
                            drawSeries(tech.vwapSeries, ChartVwap.copy(alpha = 0.8f), 1.6f)
                        }

                        // Dashed Future Price Projection Curve + Confidence Envelope
                        if (hasProj) {
                            val startX = (slice.lastIndex * stepX) + stepX * 0.5f
                            val futureSpanW = (w - startX - 8f).coerceAtLeast(16f)
                            val totalSteps = (projectionPoints.size - 1).coerceAtLeast(1)

                            fun xOfStep(idx: Int): Float =
                                startX + (idx.toFloat() / totalSteps.toFloat()) * futureSpanW

                            // Shaded ATR confidence band polygon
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
                            drawPath(bandPath, color = projColor.copy(alpha = 0.13f))

                            // Dashed upper & lower confidence cone envelope lines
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
                            drawPath(upperEnvPath, color = projColor.copy(alpha = 0.45f), style = Stroke(width = 1.4f, pathEffect = envDash))
                            drawPath(lowerEnvPath, color = projColor.copy(alpha = 0.45f), style = Stroke(width = 1.4f, pathEffect = envDash))

                            // Bold Dashed Future Trajectory Line
                            val projPath = Path().apply {
                                moveTo(xOfStep(0), yOf(projectionPoints[0].price))
                                for (k in 1 until projectionPoints.size) {
                                    lineTo(xOfStep(k), yOf(projectionPoints[k].price))
                                }
                            }
                            drawPath(
                                path = projPath,
                                color = projColor,
                                style = Stroke(
                                    width = 3.4f,
                                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(13f, 8f), 0f)
                                )
                            )

                            // Horizontal dotted guide at final projected target
                            val endPt = projectionPoints.last()
                            val endOffset = Offset(xOfStep(projectionPoints.lastIndex), yOf(endPt.price))
                            drawLine(
                                color = projColor.copy(alpha = 0.40f),
                                start = Offset(histW, endOffset.y),
                                end = Offset(w, endOffset.y),
                                strokeWidth = 1.2f,
                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 4f))
                            )

                            // Waypoint dots at intermediate steps + glowing target node at final step
                            for (k in 3 until projectionPoints.size step 3) {
                                drawCircle(
                                    color = projColor,
                                    radius = 3.5f,
                                    center = Offset(xOfStep(k), yOf(projectionPoints[k].price))
                                )
                            }
                            drawCircle(projColor.copy(alpha = 0.28f), radius = 10f, center = endOffset)
                            drawCircle(projColor, radius = 5.2f, center = endOffset)
                        }
                    }

                    // Physical Left Price Axis Labels (collision-free regardless of RTL/LTR)
                    Text(
                        text = TechnicalBrainEngine.formatSmartPrice(hiP),
                        style = MonoNumberStyle.copy(fontSize = 10.sp),
                        color = StormTextMuted,
                        modifier = Modifier
                            .align(AbsoluteAlignment.TopLeft)
                            .padding(2.dp)
                    )
                    Text(
                        text = TechnicalBrainEngine.formatSmartPrice(loP),
                        style = MonoNumberStyle.copy(fontSize = 10.sp),
                        color = StormTextMuted,
                        modifier = Modifier
                            .align(AbsoluteAlignment.BottomLeft)
                            .padding(bottom = 36.dp, start = 2.dp)
                    )
                }
            }

            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                LegendDot("EMA20", ChartEma20)
                LegendDot("EMA50", ChartEma50)
                LegendDot("VWAP", ChartVwap)
                LegendDot("POC", WarnAmber)
                LegendDot("مسیر آینده", when (analysis.consensus.direction) {
                    SignalDirection.LONG -> BullEmeraldGlow
                    SignalDirection.SHORT -> BearCrimsonGlow
                    SignalDirection.NEUTRAL -> WarnAmberGlow
                })
            }
        }
    }
}

@Composable
private fun LegendDot(label: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(color)
        )
        Spacer(Modifier.width(4.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = StormTextSecondary)
    }
}

/**
 * Animated Storm Radar Scope Canvas plotting live opportunities by score radius & direction hemisphere.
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
            .height(210.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(
                Brush.radialGradient(
                    colors = listOf(Color(0xFF0E2336), StormBgDeep)
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize().padding(14.dp)) {
            val rMax = min(size.width, size.height) * 0.46f
            val center = Offset(size.width * 0.5f, size.height * 0.5f)

            for (k in 1..4) {
                drawCircle(
                    color = AccentCyan.copy(alpha = 0.16f),
                    radius = rMax * (k / 4f),
                    center = center,
                    style = Stroke(width = 1.2f)
                )
            }
            drawLine(AccentCyan.copy(alpha = 0.14f), Offset(center.x - rMax, center.y), Offset(center.x + rMax, center.y), 1f)
            drawLine(AccentCyan.copy(alpha = 0.14f), Offset(center.x, center.y - rMax), Offset(center.x, center.y + rMax), 1f)

            val rad = sweepAngle * (PI / 180.0)
            val beamEnd = Offset(
                center.x + (rMax * cos(rad)).toFloat(),
                center.y + (rMax * sin(rad)).toFloat()
            )
            drawLine(
                brush = Brush.linearGradient(listOf(AccentCyan.copy(alpha = 0.05f), AccentCyan.copy(alpha = 0.85f)), center, beamEnd),
                start = center,
                end = beamEnd,
                strokeWidth = 2.6f
            )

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
                val col = directionColor(c.direction)
                drawCircle(col.copy(alpha = 0.25f), radius = 11f, center = Offset(bx, by))
                drawCircle(col, radius = 5f, center = Offset(bx, by))
            }
        }

        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            LegendDot("پامپ / خرید (${candidates.count { it.direction == SignalDirection.LONG }})", BullEmerald)
            LegendDot("دامپ / فروش (${candidates.count { it.direction == SignalDirection.SHORT }})", BearCrimson)
            LegendDot("تحت نظر (${candidates.count { it.direction == SignalDirection.NEUTRAL }})", WarnAmber)
        }
    }
}

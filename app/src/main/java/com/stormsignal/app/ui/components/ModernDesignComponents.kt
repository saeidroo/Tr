package com.stormsignal.app.ui.components

import android.content.res.Configuration
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.stormsignal.app.R
import com.stormsignal.app.domain.alerts.OpportunityAlertPolicy
import com.stormsignal.app.domain.engine.TechnicalBrainEngine
import com.stormsignal.app.domain.model.HistoricalPatternRepeatStats
import com.stormsignal.app.domain.model.OpportunityLifecycle
import com.stormsignal.app.domain.model.RadarBucket
import com.stormsignal.app.domain.model.RadarCandidate
import com.stormsignal.app.domain.model.SignalDirection
import com.stormsignal.app.domain.model.SignalVerdict
import com.stormsignal.app.ui.theme.MonoNumberStyle
import com.stormsignal.app.ui.theme.StormSignalTheme
import com.stormsignal.app.ui.theme.StormTheme
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

@Composable
private fun rememberAnimationsEnabled(): Boolean {
    if (LocalInspectionMode.current) return false
    val context = LocalContext.current
    return remember(context) {
        runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            ) > 0f
        }.getOrDefault(true)
    }
}

@Composable
private fun rememberIsResumed(): Boolean {
    if (LocalInspectionMode.current) return false
    val lifecycleOwner = LocalLifecycleOwner.current
    var isResumed by remember(lifecycleOwner) {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }
    DisposableEffect(lifecycleOwner) {
        val obs = LifecycleEventObserver { _, _ ->
            isResumed = lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
    }
    return isResumed
}

@Composable
fun semanticDirectionColor(direction: SignalDirection): Color {
    val c = StormTheme.colors
    return when (direction) {
        SignalDirection.LONG -> c.bull
        SignalDirection.SHORT -> c.bear
        SignalDirection.NEUTRAL -> c.info
    }
}

fun semanticDirectionIcon(direction: SignalDirection): ImageVector = when (direction) {
    SignalDirection.LONG -> Icons.Rounded.ArrowUpward
    SignalDirection.SHORT -> Icons.Rounded.ArrowDownward
    SignalDirection.NEUTRAL -> Icons.Rounded.Remove
}

@Composable
fun lifecycleStyle(stage: OpportunityLifecycle): Triple<Color, Color, ImageVector> {
    val c = StormTheme.colors
    return when (stage) {
        OpportunityLifecycle.EARLY -> Triple(c.infoOnSoft, c.infoSoft, Icons.AutoMirrored.Rounded.TrendingUp)
        OpportunityLifecycle.CONFIRMED -> Triple(c.bullOnSoft, c.bullSoft, Icons.Rounded.CheckCircle)
        OpportunityLifecycle.LATE -> Triple(c.warnOnSoft, c.warnSoft, Icons.Rounded.Schedule)
        OpportunityLifecycle.FAILED -> Triple(c.bearOnSoft, c.bearSoft, Icons.Rounded.ErrorOutline)
        OpportunityLifecycle.INSUFFICIENT_EVIDENCE -> Triple(c.neutral, c.neutralSoft, Icons.AutoMirrored.Rounded.HelpOutline)
    }
}

fun lifecycleBadgeLabel(stage: OpportunityLifecycle): String = when (stage) {
    OpportunityLifecycle.EARLY -> "آغازین · EARLY"
    OpportunityLifecycle.CONFIRMED -> "تاییدشده · CONFIRMED"
    OpportunityLifecycle.LATE -> "دیرهنگام · LATE"
    OpportunityLifecycle.FAILED -> "ناموفق · FAILED"
    OpportunityLifecycle.INSUFFICIENT_EVIDENCE -> "شواهد ناکافی"
}

/**
 * Colored circular initials avatar — zero external image downloads.
 */
@Composable
fun AssetInitialsAvatar(
    symbol: String,
    direction: SignalDirection,
    size: Dp = 44.dp
) {
    val c = StormTheme.colors
    val clean = symbol.removeSuffix("USDT").removeSuffix("USD").ifBlank { symbol }
    val initials = clean.take(3).uppercase()
    val (bg, fg) = when (direction) {
        SignalDirection.LONG -> c.bullSoft to c.bullOnSoft
        SignalDirection.SHORT -> c.bearSoft to c.bearOnSoft
        SignalDirection.NEUTRAL -> c.infoSoft to c.infoOnSoft
    }
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(bg)
            .border(1.dp, fg.copy(alpha = 0.28f), CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = initials,
            style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = FontWeight.Bold,
                fontSize = 11.sp
            ),
            color = fg,
            maxLines = 1
        )
    }
}

/**
 * Dedicated stage pill combining color + icon + text for accessibility.
 */
@Composable
fun LifecycleStageBadge(
    lifecycle: OpportunityLifecycle,
    modifier: Modifier = Modifier
) {
    val (fg, bg, icon) = lifecycleStyle(lifecycle)
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = bg,
        border = BorderStroke(1.dp, fg.copy(alpha = 0.30f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = fg,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = lifecycleBadgeLabel(lifecycle),
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = fg,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Circular confidence/score progress ring with tabular number center readout.
 */
@Composable
fun ConfidenceProgressRing(
    score0To100: Double,
    direction: SignalDirection,
    size: Dp = 48.dp,
    modifier: Modifier = Modifier
) {
    val clamped = score0To100.coerceIn(0.0, 100.0)
    val sweepColor = semanticDirectionColor(direction)
    val trackColor = MaterialTheme.colorScheme.outlineVariant
    val desc = "اطمینان ${clamped.toInt()} درصد"
    Box(
        modifier = modifier
            .size(size)
            .semantics { contentDescription = desc },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokeWidth = 4.dp.toPx()
            val inset = strokeWidth / 2f
            val arcSize = Size(this.size.width - strokeWidth, this.size.height - strokeWidth)
            drawArc(
                color = trackColor,
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
            )
            drawArc(
                color = sweepColor,
                startAngle = -90f,
                sweepAngle = (clamped / 100.0 * 360.0).toFloat(),
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
            )
        }
        Text(
            text = "${clamped.toInt()}",
            style = MonoNumberStyle.copy(fontSize = 13.sp, fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1
        )
    }
}

/**
 * Lightweight sparkline drawn purely from provided values or directional change trend.
 */
@Composable
fun MiniSparkline(
    values: List<Double>,
    direction: SignalDirection,
    modifier: Modifier = Modifier
) {
    val strokeColor = semanticDirectionColor(direction)
    val cd = stringResource(R.string.cd_sparkline)
    Canvas(
        modifier = modifier
            .height(28.dp)
            .semantics { contentDescription = cd }
    ) {
        if (values.size < 2) return@Canvas
        val minV = values.minOrNull() ?: return@Canvas
        val maxV = values.maxOrNull() ?: return@Canvas
        val span = (maxV - minV).coerceAtLeast(1e-9)
        val w = size.width
        val h = size.height
        val pad = 2.dp.toPx()
        val path = Path()
        val fill = Path()
        values.forEachIndexed { idx, v ->
            val x = (idx.toFloat() / (values.size - 1).coerceAtLeast(1)) * w
            val y = h - pad - ((v - minV) / span).toFloat() * (h - pad * 2f)
            if (idx == 0) {
                path.moveTo(x, y)
                fill.moveTo(x, h)
                fill.lineTo(x, y)
            } else {
                path.lineTo(x, y)
                fill.lineTo(x, y)
            }
        }
        fill.lineTo(w, h)
        fill.close()
        drawPath(
            path = fill,
            brush = Brush.verticalGradient(
                listOf(strokeColor.copy(alpha = 0.22f), Color.Transparent)
            )
        )
        drawPath(
            path = path,
            color = strokeColor,
            style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
        )
    }
}

/**
 * Matte institutional Canvas radar scope.
 * Automatically stops its rotating sweep animation when not visible OR when system animator scale is 0.
 */
@Composable
fun ModernRadarScope(
    candidates: List<RadarCandidate>,
    modifier: Modifier = Modifier,
    isActive: Boolean = true
) {
    val c = StormTheme.colors
    val animationsEnabled = rememberAnimationsEnabled()
    val isResumed = rememberIsResumed()
    val shouldAnimate = isActive && isResumed && animationsEnabled

    val sweepAngle = if (shouldAnimate) {
        val transition = rememberInfiniteTransition(label = "modern_radar_sweep")
        val angle by transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(tween(4800, easing = LinearEasing), RepeatMode.Restart),
            label = "radar_angle"
        )
        angle
    } else {
        42f
    }

    val cd = stringResource(R.string.cd_radar_scope)
    val longCount = candidates.count { it.direction == SignalDirection.LONG }
    val shortCount = candidates.count { it.direction == SignalDirection.SHORT }
    val neutralCount = candidates.count { it.direction == SignalDirection.NEUTRAL }
    val ringColor = MaterialTheme.colorScheme.outline

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .semantics { contentDescription = "$cd: $longCount صعودی، $shortCount نزولی" },
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(208.dp),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val rMax = min(size.width, size.height) * 0.45f
                    val center = Offset(size.width / 2f, size.height / 2f)

                    // Subtle inner matte backdrop disc
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(c.bull.copy(alpha = 0.08f), c.info.copy(alpha = 0.03f), Color.Transparent),
                            center = center,
                            radius = rMax * 1.05f
                        ),
                        radius = rMax * 1.05f,
                        center = center
                    )

                    // Concentric range rings
                    for (k in 1..4) {
                        drawCircle(
                            color = ringColor.copy(alpha = if (k == 4) 0.72f else 0.36f),
                            radius = rMax * (k / 4f),
                            center = center,
                            style = Stroke(width = if (k == 4) 1.4.dp.toPx() else 1.dp.toPx())
                        )
                    }
                    // Crosshairs
                    drawLine(
                        color = ringColor.copy(alpha = 0.35f),
                        start = Offset(center.x - rMax, center.y),
                        end = Offset(center.x + rMax, center.y),
                        strokeWidth = 1.dp.toPx()
                    )
                    drawLine(
                        color = ringColor.copy(alpha = 0.35f),
                        start = Offset(center.x, center.y - rMax),
                        end = Offset(center.x, center.y + rMax),
                        strokeWidth = 1.dp.toPx()
                    )

                    // Gentle sweep wedge (static resting angle when animations paused/disabled)
                    drawArc(
                        brush = Brush.radialGradient(
                            colors = listOf(c.bull.copy(alpha = 0.22f), Color.Transparent),
                            center = center,
                            radius = rMax
                        ),
                        startAngle = sweepAngle - 40f,
                        sweepAngle = 40f,
                        useCenter = true,
                        topLeft = Offset(center.x - rMax, center.y - rMax),
                        size = Size(rMax * 2f, rMax * 2f)
                    )
                    val rad = sweepAngle * (PI / 180.0)
                    val end = Offset(
                        center.x + (rMax * cos(rad)).toFloat(),
                        center.y + (rMax * sin(rad)).toFloat()
                    )
                    drawLine(
                        color = c.bull.copy(alpha = 0.85f),
                        start = center,
                        end = end,
                        strokeWidth = 2.dp.toPx(),
                        cap = StrokeCap.Round
                    )

                    // Candidate blips positioned by confidence radius & direction sector
                    candidates.take(20).forEachIndexed { idx, cand ->
                        val normDist = (1.0 - ((cand.unifiedScore - 30.0) / 70.0).coerceIn(0.10, 0.92)).toFloat()
                        val deg = when (cand.direction) {
                            SignalDirection.LONG -> -70.0 + ((idx * 37) % 140)
                            SignalDirection.SHORT -> 110.0 + ((idx * 37) % 140)
                            SignalDirection.NEUTRAL -> (idx * 53) % 360.0
                        }
                        val aRad = deg * (PI / 180.0)
                        val pt = Offset(
                            center.x + (rMax * normDist * cos(aRad)).toFloat(),
                            center.y + (rMax * normDist * sin(aRad)).toFloat()
                        )
                        val dotColor = when (cand.direction) {
                            SignalDirection.LONG -> c.bull
                            SignalDirection.SHORT -> c.bear
                            SignalDirection.NEUTRAL -> c.info
                        }
                        val isPriority = cand.lifecycle == OpportunityLifecycle.CONFIRMED ||
                            cand.lifecycle == OpportunityLifecycle.EARLY
                        if (isPriority) {
                            drawCircle(dotColor.copy(alpha = 0.25f), radius = 10.dp.toPx(), center = pt)
                        }
                        drawCircle(dotColor, radius = if (isPriority) 5.dp.toPx() else 3.8.dp.toPx(), center = pt)
                        drawCircle(Color.White.copy(alpha = 0.88f), radius = 1.6.dp.toPx(), center = pt)
                    }
                    drawCircle(c.bull.copy(alpha = 0.25f), radius = 7.dp.toPx(), center = center)
                    drawCircle(c.bull, radius = 3.dp.toPx(), center = center)
                }
            }

            // Accessible legend row (color + arrow + count)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                ScopeLegendItem(Icons.Rounded.ArrowUpward, "صعودی ($longCount)", c.bull)
                ScopeLegendItem(Icons.Rounded.ArrowDownward, "نزولی ($shortCount)", c.bear)
                ScopeLegendItem(Icons.Rounded.Remove, "خنثی ($neutralCount)", c.info)
            }
        }
    }
}

@Composable
private fun ScopeLegendItem(icon: ImageVector, label: String, color: Color) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = color, modifier = Modifier.size(14.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
    }
}

/**
 * In-app foreground opportunity banner — neutral tone, 1-tap open, 48dp dismiss.
 */
@Composable
fun OpportunityAlertBanner(
    alert: OpportunityAlertPolicy.OpportunityAlertInput?,
    onOpenSymbol: (String) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val c = StormTheme.colors
    AnimatedVisibility(
        visible = alert != null,
        enter = expandVertically() + fadeIn(),
        exit = shrinkVertically() + fadeOut(),
        modifier = modifier
    ) {
        if (alert != null) {
            val accent = semanticDirectionColor(alert.direction)
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .clickable { onOpenSymbol(alert.symbol) }
                    .testTag("in_app_opportunity_banner"),
                shape = RoundedCornerShape(16.dp),
                color = c.surfaceElevated,
                border = BorderStroke(1.dp, accent.copy(alpha = 0.50f))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.NotificationsActive,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(20.dp)
                    )
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = OpportunityAlertPolicy.formatSingleTitle(alert),
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = OpportunityAlertPolicy.formatSingleBody(alert),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "بستن بنر هشدار",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }
}

/**
 * Modern candidate card with initials avatar, lifecycle badge, confidence ring, sparkline, and 1-line reason.
 */
@Composable
fun ModernRadarCandidateCard(
    candidate: RadarCandidate,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    sparklineValues: List<Double> = emptyList(),
    showProExtras: Boolean = false
) {
    val c = StormTheme.colors
    val dirColor = semanticDirectionColor(candidate.direction)
    val dirIcon = semanticDirectionIcon(candidate.direction)
    val derivedSpark = remember(candidate.symbol, candidate.change24hPct, candidate.price, sparklineValues) {
        if (sparklineValues.size >= 2) sparklineValues
        else {
            val end = candidate.price.coerceAtLeast(1e-9)
            val start = end / (1.0 + candidate.change24hPct.coerceIn(-40.0, 40.0) / 100.0)
            val delta = end - start
            listOf(
                start,
                start + delta * 0.25,
                start + delta * 0.18,
                start + delta * 0.55,
                start + delta * 0.48,
                start + delta * 0.80,
                end
            )
        }
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("radar_card_${candidate.symbol}"),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                AssetInitialsAvatar(symbol = candidate.baseAsset.ifBlank { candidate.symbol }, direction = candidate.direction)
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = candidate.symbol,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Icon(
                            imageVector = dirIcon,
                            contentDescription = OpportunityAlertPolicy.directionLabelFa(candidate.direction),
                            tint = dirColor,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = OpportunityAlertPolicy.directionLabelFa(candidate.direction),
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = dirColor,
                            maxLines = 1
                        )
                    }
                    LifecycleStageBadge(lifecycle = candidate.lifecycle)
                }
                ConfidenceProgressRing(
                    score0To100 = candidate.unifiedScore,
                    direction = candidate.direction,
                    size = 48.dp
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = TechnicalBrainEngine.formatSmartPrice(candidate.price),
                        style = MonoNumberStyle.copy(fontSize = 18.sp, fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1
                    )
                    val chgSign = if (candidate.change24hPct >= 0) "+" else ""
                    val chgColor = if (candidate.change24hPct >= 0) c.bull else c.bear
                    Text(
                        text = "$chgSign${"%.2f".format(candidate.change24hPct)}% (۲۴h)",
                        style = MonoNumberStyle.copy(fontSize = 12.sp),
                        color = chgColor,
                        maxLines = 1
                    )
                }
                MiniSparkline(
                    values = derivedSpark,
                    direction = candidate.direction,
                    modifier = Modifier.width(88.dp)
                )
            }

            if (!candidate.radarModelValidated) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = c.warnSoft,
                    border = BorderStroke(1.dp, c.warnOnSoft.copy(alpha = 0.25f))
                ) {
                    val weightPct = (candidate.radarModelWeightApplied * 100.0).coerceIn(0.0, 100.0)
                    Text(
                        text = "مدل رادار اعتبارسنجی‌نشده · سهم اعمال‌شده: ${"%.0f".format(weightPct)}٪ (سقف ۱۰٪)",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                        color = c.warnOnSoft,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            candidate.historicalRepeat?.let { repeat ->
                val hasRepeats = repeat.repeatCount > 0 || repeat.regimeSampleCount > 0
                val badgeBg = if (hasRepeats) {
                    MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f)
                } else {
                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
                }
                val badgeFg = if (hasRepeats) {
                    MaterialTheme.colorScheme.onSecondaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                }
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("radar_repeat_badge_${candidate.symbol}"),
                    shape = RoundedCornerShape(10.dp),
                    color = badgeBg,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Schedule,
                                contentDescription = "تکرار تاریخی الگو",
                                tint = badgeFg,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = repeat.badgeTextFa,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = badgeFg,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (showProExtras || repeat.regimeSampleCount > 0) {
                            Text(
                                text = repeat.offlineModelNoteFa,
                                style = MaterialTheme.typography.labelSmall,
                                color = c.textMuted,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            Text(
                text = candidate.reasonFa.ifBlank { "داده تحلیلی جدید ثبت شده است." },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            if (showProExtras) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    val rvolText = if (candidate.rvol.isFinite()) "${"%.2f".format(candidate.rvol)}x" else "ناموجود"
                    val atrText = if (candidate.atrPct.isFinite()) "${"%.2f".format(candidate.atrPct)}%" else "ناموجود"
                    val techText = if (candidate.techScore10.isFinite()) "%.1f".format(candidate.techScore10) else "—"
                    val histText = if (candidate.histScore10.isFinite()) "%.1f".format(candidate.histScore10) else "—"
                    Text(
                        text = "RVOL $rvolText · ATR $atrText",
                        style = MonoNumberStyle.copy(fontSize = 11.sp),
                        color = c.textMuted
                    )
                    Text(
                        text = "تکنیکال $techText · تاریخی $histText",
                        style = MonoNumberStyle.copy(fontSize = 11.sp),
                        color = c.textMuted
                    )
                }
                candidate.factorBreakdown?.let { breakdown ->
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "امتیاز رتبه‌بندی (نه احتمال سود) · ${breakdown.rankingRationaleFa}",
                            style = MaterialTheme.typography.labelSmall,
                            color = c.textMuted,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (breakdown.missingFactors.isNotEmpty()) {
                            Text(
                                text = "عوامل ناموجود (${breakdown.missingFactors.size}): ${breakdown.missingFactors.joinToString("، ")}",
                                style = MaterialTheme.typography.labelSmall,
                                color = c.warnOnSoft,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Calm pulsing skeleton card shown while scanning/loading candidates.
 */
@Composable
fun RadarSkeletonCard(modifier: Modifier = Modifier) {
    val animationsEnabled = rememberAnimationsEnabled()
    val alpha = if (animationsEnabled) {
        val t = rememberInfiniteTransition(label = "skeleton_pulse")
        val a by t.animateFloat(
            initialValue = 0.35f,
            targetValue = 0.72f,
            animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
            label = "skeleton_alpha"
        )
        a
    } else 0.45f
    val bone = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = alpha)

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(modifier = Modifier.size(44.dp).clip(CircleShape).background(bone))
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(modifier = Modifier.fillMaxWidth(0.45f).height(14.dp).clip(RoundedCornerShape(8.dp)).background(bone))
                    Box(modifier = Modifier.fillMaxWidth(0.60f).height(12.dp).clip(RoundedCornerShape(8.dp)).background(bone))
                }
                Box(modifier = Modifier.size(48.dp).clip(CircleShape).background(bone))
            }
            Box(modifier = Modifier.fillMaxWidth(0.85f).height(12.dp).clip(RoundedCornerShape(8.dp)).background(bone))
        }
    }
}

@Composable
fun ModernEmptyStateCard(
    title: String,
    subtitle: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    icon: ImageVector = Icons.Rounded.Radar,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = StormTheme.colors.info,
                modifier = Modifier.size(40.dp)
            )
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (actionLabel != null && onAction != null) {
                Button(
                    onClick = onAction,
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text(actionLabel)
                }
            }
        }
    }
}

@Composable
fun ModernErrorStateCard(
    message: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    val c = StormTheme.colors
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = c.bearSoft,
        border = BorderStroke(1.dp, c.bear.copy(alpha = 0.45f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.ErrorOutline,
                contentDescription = null,
                tint = c.bearOnSoft,
                modifier = Modifier.size(32.dp)
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = c.bearOnSoft
            )
            Button(
                onClick = onRetry,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text(stringResource(R.string.action_retry))
            }
        }
    }
}

private val previewCandidateConfirmed = RadarCandidate(
    symbol = "SOLUSDT",
    baseAsset = "SOL",
    price = 184.62,
    change24hPct = 4.35,
    quoteVolume24h = 250_000_000.0,
    direction = SignalDirection.LONG,
    bucket = RadarBucket.PRE_PUMP,
    pumpScore = 78.0,
    dumpScore = 22.0,
    unifiedScore = 76.0,
    rvol = 1.85,
    squeezeOn = true,
    atrPct = 2.4,
    rsi14 = 59.0,
    reasonFa = "هم‌راستایی ساختار صعودی و حجم نسبی بالاتر از میانگین",
    source = "BINANCE",
    lifecycle = OpportunityLifecycle.CONFIRMED,
    historicalRepeat = HistoricalPatternRepeatStats(
        repeatCount = 7,
        barsScanned = 220,
        avgSimilarityPct = 68,
        alignedWinRatePct = 71,
        alignedDirection = SignalDirection.LONG,
        medianFwd12Pct = 4.2,
        regimeKey = "UP|MID|MID_CYCLE",
        regimeSampleCount = 0,
        offlineHistTotalSamples = 236748,
        offlineHistSymbolsCount = 61,
        badgeTextFa = "تکرار در تاریخ ارز: 7 بار (در 220 کندل · 71٪ صعودی)",
        summaryFa = "این حالت 7 بار در 220 کندل تاریخچه تکرار شده",
        offlineModelNoteFa = "مدل آفلاین تاریخی: 236,748 نمونه (61 ارز) · جدول تفکیک حالت در JSON موجود نیست"
    )
)

private val previewCandidateEarly = previewCandidateConfirmed.copy(
    symbol = "ETHUSDT",
    baseAsset = "ETH",
    price = 3420.10,
    change24hPct = -1.85,
    direction = SignalDirection.SHORT,
    unifiedScore = 64.0,
    reasonFa = "تغییر ساختار کوتاه‌مدت در تایم‌فریم ۴ ساعته",
    lifecycle = OpportunityLifecycle.EARLY
)

@Preview(name = "Radar Card Dark RTL", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES, widthDp = 360)
@Composable
private fun PreviewModernRadarCardDark() {
    StormSignalTheme(darkTheme = true) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            ModernRadarScope(listOf(previewCandidateConfirmed, previewCandidateEarly), isActive = false)
            ModernRadarCandidateCard(previewCandidateConfirmed, onClick = {})
        }
    }
}

@Preview(name = "Radar Card Light 1.3x Font", showBackground = true, fontScale = 1.3f, widthDp = 360)
@Composable
private fun PreviewModernRadarCardLightLargeFont() {
    StormSignalTheme(darkTheme = false) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            ModernRadarCandidateCard(previewCandidateEarly, onClick = {})
            OpportunityAlertBanner(
                alert = OpportunityAlertPolicy.OpportunityAlertInput(
                    symbol = "SOLUSDT",
                    direction = SignalDirection.LONG,
                    lifecycle = OpportunityLifecycle.CONFIRMED,
                    confidence0To100 = 76.0,
                    verdict = SignalVerdict.BUY,
                    rejectionCodes = emptyList(),
                    reasonFa = "هم‌راستایی ساختار صعودی"
                ),
                onOpenSymbol = {},
                onDismiss = {}
            )
        }
    }
}

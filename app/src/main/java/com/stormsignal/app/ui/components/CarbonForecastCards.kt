package com.stormsignal.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.stormsignal.app.domain.engine.TechnicalBrainEngine
import com.stormsignal.app.domain.model.MasterMarketForecast
import com.stormsignal.app.domain.model.TechnicalBrainResult
import com.stormsignal.app.ui.theme.AccentCyan
import com.stormsignal.app.ui.theme.AccentCyanSoft
import com.stormsignal.app.ui.theme.BearCrimson
import com.stormsignal.app.ui.theme.BearCrimsonGlow
import com.stormsignal.app.ui.theme.BearCrimsonSoft
import com.stormsignal.app.ui.theme.BullEmerald
import com.stormsignal.app.ui.theme.BullEmeraldGlow
import com.stormsignal.app.ui.theme.BullEmeraldSoft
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
import com.stormsignal.app.ui.theme.WarnAmberSoft
import com.stormsignal.app.ui.theme.withNeonGlow

/**
 * Carbon-Grade Master Market Forecast Card (Cyber-Neon Edition):
 * Calibrated Bull / Sideways / Bear probability split, colorful 3-scenario neon table,
 * k-NN historical candle-pattern analogs, liquidity magnets, breakout energy & reversal risk.
 */
@Composable
fun CarbonMasterForecastCard(
    forecast: MasterMarketForecast,
    modifier: Modifier = Modifier
) {
    val pFmt = { p: Double -> TechnicalBrainEngine.formatSmartPrice(p) }
    val domCol = directionColor(forecast.dominantDirection)
    val gradeCol = when (forecast.forecastGrade) {
        "S" -> NeonEmerald
        "A" -> NeonCyan
        "B" -> NeonGold
        else -> StormTextSecondary
    }

    Column(modifier = modifier.fillMaxWidth()) {
        SectionHeader(
            title = "پیش‌بینی استادانه بازار (نسخه کربن)",
            subtitle = "تلفیق ۸ لایه کمی + تطبیق الگوی تاریخی k-NN + مگنت‌های نقدینگی",
            accentColor = gradeCol
        )
        Spacer(Modifier.height(4.dp))
        StormCard(
            borderColor = domCol.copy(alpha = 0.60f),
            modifier = Modifier.testTag("carbon_master_forecast_card")
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = forecast.masterCallFa,
                            style = MaterialTheme.typography.titleSmall.withNeonGlow(domCol, blurRadius = 12f, alpha = 0.55f),
                            color = domCol,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = gradeCol.copy(alpha = 0.18f),
                        border = BorderStroke(1.2.dp, gradeCol.copy(alpha = 0.72f))
                    ) {
                        Text(
                            text = "گرید ${forecast.forecastGrade}",
                            style = MonoNumberStyle.copy(fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                .withNeonGlow(gradeCol, blurRadius = 10f, alpha = 0.65f),
                            color = gradeCol,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }

                // 3-Color Segmented Neon Probability Bar (Bull / Sideways / Bear = 100%)
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "صعود ${forecast.bullProbPct}%",
                            style = MonoNumberStyle.copy(fontSize = 11.sp).withNeonGlow(NeonEmerald, 8f, 0.50f),
                            color = NeonEmerald
                        )
                        Text(
                            text = "رنج ${forecast.sidewaysProbPct}%",
                            style = MonoNumberStyle.copy(fontSize = 11.sp).withNeonGlow(NeonGold, 8f, 0.45f),
                            color = NeonGold
                        )
                        Text(
                            text = "نزول ${forecast.bearProbPct}%",
                            style = MonoNumberStyle.copy(fontSize = 11.sp).withNeonGlow(NeonMagenta, 8f, 0.50f),
                            color = BearCrimsonGlow
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(11.dp)
                            .clip(RoundedCornerShape(99.dp))
                            .background(StormSurfaceElevated),
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(forecast.bullProbPct.coerceAtLeast(1).toFloat())
                                .height(11.dp)
                                .background(Brush.horizontalGradient(listOf(BullEmerald, NeonEmerald)))
                        )
                        Box(
                            modifier = Modifier
                                .weight(forecast.sidewaysProbPct.coerceAtLeast(1).toFloat())
                                .height(11.dp)
                                .background(Brush.horizontalGradient(listOf(WarnAmber, NeonGold)))
                        )
                        Box(
                            modifier = Modifier
                                .weight(forecast.bearProbPct.coerceAtLeast(1).toFloat())
                                .height(11.dp)
                                .background(Brush.horizontalGradient(listOf(BearCrimson, NeonMagenta)))
                        )
                    }
                }

                // Core Carbon Forecast Telemetry Badges
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    MetricBadge(
                        label = "انرژی شکست",
                        value = "${forecast.breakoutEnergyPct}%",
                        valueColor = if (forecast.breakoutEnergyPct >= 62) NeonEmerald else NeonCyan,
                        modifier = Modifier.weight(1f)
                    )
                    MetricBadge(
                        label = "ریسک برگشت",
                        value = "${forecast.reversalRiskPct}%",
                        valueColor = if (forecast.reversalRiskPct >= 58) NeonMagenta else NeonEmerald,
                        modifier = Modifier.weight(1f)
                    )
                    MetricBadge(
                        label = "انتظار ۱۲ کندل",
                        value = "${"%+.1f".format(forecast.expectedMove12Pct)}%",
                        valueColor = if (forecast.expectedMove12Pct >= 0) NeonEmerald else BearCrimsonGlow,
                        modifier = Modifier.weight(1f)
                    )
                }

                // Upper & Lower Liquidity Magnets
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp),
                        color = BearCrimsonSoft.copy(alpha = 0.34f),
                        border = BorderStroke(1.dp, NeonMagenta.copy(alpha = 0.48f))
                    ) {
                        Column(modifier = Modifier.padding(9.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("مگنت عرضه بالا", style = MaterialTheme.typography.labelSmall, color = BearCrimsonGlow)
                            Text(
                                pFmt(forecast.upperMagnetPrice),
                                style = MonoNumberStyle.copy(fontSize = 12.5.sp).withNeonGlow(NeonMagenta, 8f, 0.40f),
                                color = StormTextPrimary
                            )
                            Text(
                                forecast.upperMagnetLabelFa,
                                style = MaterialTheme.typography.labelSmall,
                                color = StormTextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Surface(
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp),
                        color = BullEmeraldSoft.copy(alpha = 0.34f),
                        border = BorderStroke(1.dp, NeonEmerald.copy(alpha = 0.48f))
                    ) {
                        Column(modifier = Modifier.padding(9.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("مگنت تقاضا پایین", style = MaterialTheme.typography.labelSmall, color = NeonEmerald)
                            Text(
                                pFmt(forecast.lowerMagnetPrice),
                                style = MonoNumberStyle.copy(fontSize = 12.5.sp).withNeonGlow(NeonEmerald, 8f, 0.40f),
                                color = StormTextPrimary
                            )
                            Text(
                                forecast.lowerMagnetLabelFa,
                                style = MaterialTheme.typography.labelSmall,
                                color = StormTextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                // Empirical k-NN Historical Candle-Pattern Analogs
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = AccentCyanSoft.copy(alpha = 0.78f),
                    border = BorderStroke(1.dp, NeonCyan.copy(alpha = 0.48f))
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            text = "تطبیق الگوی تاریخی کندل‌ها (k-NN Analog Engine)",
                            style = MaterialTheme.typography.labelMedium.withNeonGlow(NeonCyan, 8f, 0.45f),
                            color = NeonCyan
                        )
                        Text(
                            text = forecast.analog.summaryFa,
                            style = MaterialTheme.typography.bodySmall,
                            color = StormTextPrimary
                        )
                    }
                }

                // Colorful Neon Scenarios Table (BULL / BASE / BEAR)
                Text(
                    text = "جدول ۳ سناریوی معاملاتی و سطوح ماشه (Trigger Levels)",
                    style = MaterialTheme.typography.labelMedium,
                    color = StormTextSecondary
                )
                NeonTableContainer(accentColor = NeonCyan) {
                    NeonTableHeader(
                        columns = listOf("سناریو و ماشه" to 1.8f, "احتمال" to 0.7f, "هدف و بازده" to 1.3f),
                        accentColor = NeonCyan
                    )
                    forecast.scenarios.forEachIndexed { idx, sc ->
                        val sCol = when (sc.id) {
                            "BULL" -> NeonEmerald
                            "BEAR" -> NeonMagenta
                            else -> NeonGold
                        }
                        NeonTableRow(index = idx, accentColor = sCol) {
                            Column(modifier = Modifier.weight(1.8f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    sc.titleFa,
                                    style = MaterialTheme.typography.labelLarge.withNeonGlow(sCol, 7f, 0.40f),
                                    color = sCol
                                )
                                Text(
                                    text = sc.triggerLabelFa,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = StormTextSecondary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Box(modifier = Modifier.weight(0.7f), contentAlignment = Alignment.Center) {
                                NeonColorPill(text = "${sc.probabilityPct}%", color = sCol)
                            }
                            Column(modifier = Modifier.weight(1.3f), horizontalAlignment = Alignment.End) {
                                Text(
                                    text = pFmt(sc.targetPrice),
                                    style = MonoNumberStyle.copy(fontSize = 11.5.sp),
                                    color = StormTextPrimary,
                                    textAlign = TextAlign.End
                                )
                                Text(
                                    text = "${"%+.1f".format(sc.movePct)}%",
                                    style = MonoNumberStyle.copy(fontSize = 10.5.sp).withNeonGlow(sCol, 6f, 0.45f),
                                    color = sCol
                                )
                            }
                        }
                        if (idx < forecast.scenarios.lastIndex) {
                            HorizontalDivider(color = StormBorder.copy(alpha = 0.35f))
                        }
                    }
                }
            }
        }
    }
}

/**
 * Institutional Pure Price Action & Full 8-Factor Goichi Hosoda Ichimoku Kinko Hyo Card.
 */
@Composable
fun PriceActionIchimokuCard(
    tech: TechnicalBrainResult,
    modifier: Modifier = Modifier
) {
    val pFmt = { p: Double -> TechnicalBrainEngine.formatSmartPrice(p) }
    val ichi = tech.ichimoku
    val pa = tech.priceAction

    val ichiCol = if (ichi.valid && ichi.score0To10.isFinite()) scoreColor10(ichi.score0To10) else StormTextMuted
    val paCol = scoreColor10(pa.score0To10)

    Column(modifier = modifier.fillMaxWidth()) {
        SectionHeader(
            title = "تحلیل تخصصی ایچیموکو و پرایس‌اکشن",
            subtitle = "ایچیموکو ۸ فاکتوره (کومو، چیکو، چرخش ابر آینده) + الگوهای کندلی، S/R Flip و فیلتر فیک‌اوت",
            accentColor = NeonPurple
        )
        Spacer(Modifier.height(4.dp))
        StormCard(
            borderColor = NeonPurple.copy(alpha = 0.55f),
            modifier = Modifier.testTag("price_action_ichimoku_card")
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Top Dual Score Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MetricBadge(
                        "امتیاز ایچیموکو",
                        if (ichi.valid && ichi.score0To10.isFinite()) "${"%.1f".format(ichi.score0To10)}/10" else "—",
                        ichiCol,
                        Modifier.weight(1f)
                    )
                    MetricBadge("امتیاز پرایس‌اکشن", "${"%.1f".format(pa.score0To10)}/10", paCol, Modifier.weight(1f))
                    MetricBadge(
                        "آشفتگی CHOP",
                        if (pa.choppinessIndex.isFinite()) "${"%.0f".format(pa.choppinessIndex)}" else "—",
                        when {
                            !pa.choppinessIndex.isFinite() -> StormTextMuted
                            pa.choppinessIndex > 60.0 -> NeonMagenta
                            pa.choppinessIndex < 42.0 -> NeonEmerald
                            else -> NeonGold
                        },
                        Modifier.weight(1f)
                    )
                }

                // Ichimoku Kinko Hyo Section
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(13.dp),
                    color = StormSurfaceElevated.copy(alpha = 0.86f),
                    border = BorderStroke(1.dp, ichiCol.copy(alpha = 0.45f))
                ) {
                    Column(modifier = Modifier.padding(11.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "ایچیموکو کینکو هیو (۸ فاکتوره)",
                                style = MaterialTheme.typography.titleSmall.withNeonGlow(ichiCol, 9f, 0.45f),
                                color = ichiCol
                            )
                            NeonColorPill(
                                text = when {
                                    !ichi.valid || ichi.priceVsCloud == "UNKNOWN" -> "داده ناکافی"
                                    ichi.priceVsCloud == "ABOVE" -> "بالای ابر کومو"
                                    ichi.priceVsCloud == "BELOW" -> "زیر ابر کومو"
                                    else -> "داخل ابر (تردید)"
                                },
                                color = ichiCol
                            )
                        }
                        Text(ichi.summaryFa, style = MaterialTheme.typography.bodySmall, color = StormTextPrimary)
                        Text(
                            text = if (ichi.valid) {
                                "${ichi.kumoTwistFa} · چیکو: ${if (ichi.chikouOpenSpace) "فضای باز تاییدشده ✓" else "درگیر قیمت/ابر"}"
                            } else {
                                "ایچیموکو دقیق ۹/۲۶/۵۲ (جابه‌جایی ۲۶) در این تاریخچه محاسبه نشده است"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = StormTextSecondary
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            MetricBadge("تنکان (۹)", if (ichi.valid) pFmt(ichi.tenkan) else "—", NeonCyan, Modifier.weight(1f))
                            MetricBadge("کیجون (۲۶)", if (ichi.valid) pFmt(ichi.kijun) else "—", NeonGold, Modifier.weight(1f))
                            MetricBadge(
                                "فاصله کیجون",
                                if (ichi.valid && ichi.kijunDistAtr.isFinite()) "${"%+.1f".format(ichi.kijunDistAtr)} ATR" else "—",
                                if (ichi.valid && ichi.flatKijunMagnet && ichi.kijunDistAtr.isFinite() && kotlin.math.abs(ichi.kijunDistAtr) > 2.4) NeonGold else StormTextPrimary,
                                Modifier.weight(1f)
                            )
                        }
                    }
                }

                // Pure Price Action Section
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(13.dp),
                    color = StormSurfaceElevated.copy(alpha = 0.86f),
                    border = BorderStroke(1.dp, paCol.copy(alpha = 0.45f))
                ) {
                    Column(modifier = Modifier.padding(11.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "پرایس‌اکشن خالص و ساختار کندلی",
                                style = MaterialTheme.typography.titleSmall.withNeonGlow(paCol, 9f, 0.45f),
                                color = paCol
                            )
                            DirectionPill(pa.patternDirection, if (pa.bosBodyConfirmed) "BOS با بدنه ✓" else pa.patternDirection.labelFa)
                        }
                        Text("الگوی شناسایی‌شده: ${pa.patternNameFa}", style = MaterialTheme.typography.bodySmall, color = StormTextPrimary, fontWeight = FontWeight.Medium)
                        Text("تبدیل سطوح: ${pa.srFlipZoneFa}", style = MaterialTheme.typography.labelSmall, color = StormTextSecondary)
                        if (pa.liquidityPoolFa.isNotBlank()) {
                            Text(pa.liquidityPoolFa, style = MaterialTheme.typography.labelSmall, color = NeonCyan)
                        }
                        Text(
                            text = "برخورد حمایت: ${pa.supportTouches} بار | برخورد مقاومت: ${pa.resistanceTouches} بار | کارایی روند ER=${if (pa.efficiencyRatio.isFinite()) "%.2f".format(pa.efficiencyRatio) else "—"}",
                            style = MaterialTheme.typography.labelSmall,
                            color = StormTextMuted
                        )
                        if (pa.fakeoutWarningFa.isNotBlank()) {
                            Surface(
                                shape = RoundedCornerShape(9.dp),
                                color = WarnAmberSoft.copy(alpha = 0.58f),
                                border = BorderStroke(1.dp, NeonGold.copy(alpha = 0.65f))
                            ) {
                                Text(
                                    text = "⚠ ${pa.fakeoutWarningFa}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = WarnAmberGlow,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Compact Carbon Forecast Probability Strip for the Dashboard Active Snapshot card.
 */
@Composable
fun CompactCarbonForecastStrip(
    forecast: MasterMarketForecast,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = StormSurfaceElevated.copy(alpha = 0.85f),
        border = BorderStroke(1.dp, NeonCyan.copy(alpha = 0.35f))
    ) {
        Column(modifier = Modifier.padding(9.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "پیش‌بینی کربن (گرید ${forecast.forecastGrade})",
                    style = MaterialTheme.typography.labelMedium.withNeonGlow(NeonCyan, 8f, 0.45f),
                    color = NeonCyan
                )
                Text(
                    text = "صعود ${forecast.bullProbPct}% · رنج ${forecast.sidewaysProbPct}% · نزول ${forecast.bearProbPct}%",
                    style = MonoNumberStyle.copy(fontSize = 10.sp),
                    color = StormTextPrimary
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(7.dp)
                    .clip(RoundedCornerShape(99.dp)),
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Box(modifier = Modifier.weight(forecast.bullProbPct.coerceAtLeast(1).toFloat()).height(7.dp).background(NeonEmerald))
                Box(modifier = Modifier.weight(forecast.sidewaysProbPct.coerceAtLeast(1).toFloat()).height(7.dp).background(NeonGold))
                Box(modifier = Modifier.weight(forecast.bearProbPct.coerceAtLeast(1).toFloat()).height(7.dp).background(NeonMagenta))
            }
        }
    }
}

private fun scoreColor10(score: Double): Color = when {
    score >= 5.8 -> NeonEmerald
    score <= 4.2 -> BearCrimsonGlow
    else -> NeonGold
}

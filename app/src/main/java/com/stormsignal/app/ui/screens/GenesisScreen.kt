package com.stormsignal.app.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.stormsignal.app.domain.model.GenesisLesson
import com.stormsignal.app.domain.model.SignalDirection
import com.stormsignal.app.ui.StormUiState
import com.stormsignal.app.ui.components.DirectionPill
import com.stormsignal.app.ui.components.MetricBadge
import com.stormsignal.app.ui.components.NeonColorPill
import com.stormsignal.app.ui.components.ScoreProgressBar
import com.stormsignal.app.ui.components.SectionHeader
import com.stormsignal.app.ui.components.StormCard
import com.stormsignal.app.ui.components.directionColor
import com.stormsignal.app.ui.theme.AccentCyan
import com.stormsignal.app.ui.theme.AccentCyanSoft
import com.stormsignal.app.ui.theme.AccentIndigo
import com.stormsignal.app.ui.theme.BearCrimsonGlow
import com.stormsignal.app.ui.theme.BullEmeraldGlow
import com.stormsignal.app.ui.theme.MonoNumberStyle
import com.stormsignal.app.ui.theme.NeonCyan
import com.stormsignal.app.ui.theme.NeonEmerald
import com.stormsignal.app.ui.theme.NeonGold
import com.stormsignal.app.ui.theme.NeonMagenta
import com.stormsignal.app.ui.theme.NeonPurple
import com.stormsignal.app.ui.theme.StormBorder
import com.stormsignal.app.ui.theme.StormSurfaceElevated
import com.stormsignal.app.ui.theme.StormTextPrimary
import com.stormsignal.app.ui.theme.StormTextSecondary
import com.stormsignal.app.ui.theme.WarnAmber
import com.stormsignal.app.ui.theme.WarnAmberGlow
import com.stormsignal.app.ui.theme.withNeonGlow

@Composable
fun GenesisScreen(
    state: StormUiState
) {
    val analysis = state.analysis
    if (analysis == null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("ابتدا یک نماد را تحلیل کنید تا ۶۴ درس جنسیس بارگذاری شوند.", style = MaterialTheme.typography.bodyMedium, color = StormTextSecondary)
        }
        return
    }

    val g = analysis.genesis
    var filterMode by remember { mutableStateOf("ALL") }
    var selectedDomain by remember { mutableStateOf<String?>(null) }

    val filteredLessons = remember(g.lessons, filterMode, selectedDomain) {
        g.lessons.filter { lesson ->
            val matchDomain = selectedDomain == null || lesson.domainId == selectedDomain
            val matchMode = when (filterMode) {
                "DIR" -> lesson.isDirectional && lesson.available
                "GATE" -> !lesson.isDirectional && lesson.available
                "BULL" -> lesson.available && lesson.isDirectional && lesson.stance == SignalDirection.LONG
                "BEAR" -> lesson.available && lesson.isDirectional && lesson.stance == SignalDirection.SHORT
                "UNAVAIL" -> !lesson.available
                else -> true
            }
            matchDomain && matchMode
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("genesis_lazy_column"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Overview Card highlighting expert domain-weighted directional vs quality gate separation
        item {
            SectionHeader(
                title = "طوفان جنسیس ۶۴ درس (${analysis.canonicalSymbol})",
                subtitle = "وزن‌دهی تخصصی ۷ دامنه کمی + جداسازی کامل گیت‌های کیفیت و ریسک",
                accentColor = NeonPurple
            )
            Spacer(Modifier.height(4.dp))
            StormCard(borderColor = directionColor(g.direction).copy(alpha = 0.60f)) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                "اجماع ۶۴ درس جنسیس",
                                style = MaterialTheme.typography.titleMedium.withNeonGlow(directionColor(g.direction), 12f, 0.50f),
                                color = StormTextPrimary
                            )
                            Text(
                                text = "اطمینان جنسیس: ${"%.0f".format(g.confidence)}% · دامنه‌های خنثی: ${g.neutralDomains}",
                                style = MaterialTheme.typography.labelSmall,
                                color = StormTextSecondary
                            )
                        }
                        DirectionPill(g.direction)
                    }
                    val riskTxt = if (g.riskScore0To10.isFinite()) "%.1f".format(g.riskScore0To10) else "—"
                    val ctxTxt = if (g.contextualScore0To10.isFinite()) "%.1f".format(g.contextualScore0To10) else "—"
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MetricBadge("جهت‌دار", "${"%.1f".format(g.directionalScore0To10)}/10", directionColor(g.direction), Modifier.weight(1f))
                        MetricBadge("گیت کیفیت", "${"%.1f".format(g.qualityGateScore0To10)}/10", AccentCyan, Modifier.weight(1f))
                        MetricBadge("ریسک/زمینه", "$riskTxt / $ctxTxt", StormTextPrimary, Modifier.weight(1f))
                    }
                    Text(
                        text = "فعال: ${g.availableLessonCount}/${g.registryCount} · ناموجود: ${g.unavailableLessonCount} · دامنه‌ها: ${g.bullDomains} صعودی / ${g.bearDomains} نزولی",
                        style = MaterialTheme.typography.labelSmall,
                        color = StormTextSecondary
                    )
                    if (g.riskVetoReasonsFa.isNotEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = WarnAmber.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, WarnAmber.copy(alpha = 0.45f))
                        ) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text("هشدارهای گیت ریسک جنسیس:", style = MaterialTheme.typography.labelMedium, color = WarnAmberGlow)
                                g.riskVetoReasonsFa.forEach { veto ->
                                    Text("• $veto", style = MaterialTheme.typography.bodySmall, color = StormTextPrimary)
                                }
                            }
                        }
                    }
                }
            }
        }

        // Previous-Day Completed Daily Candle Intelligence (Zero Look-Ahead)
        g.previousDaySummary?.let { pday ->
            item {
                val pCol = if (pday.available) directionColor(pday.direction) else WarnAmber
                SectionHeader(
                    title = "هوش کندل کامل روزانه قبلی (درس ۶۰)",
                    subtitle = "تحلیل صرفاً بر اساس آخرین کندل بسته‌شده 1D بدون کندل ناقص جاری"
                )
                Spacer(Modifier.height(4.dp))
                StormCard(
                    borderColor = pCol.copy(alpha = 0.48f),
                    modifier = Modifier.testTag("genesis_previous_day_card")
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = pday.summaryFa,
                                style = MaterialTheme.typography.bodySmall,
                                color = StormTextPrimary,
                                modifier = Modifier.weight(1f)
                            )
                            if (pday.available) {
                                DirectionPill(pday.direction, "${"%.1f".format(pday.score0To10)}/10")
                            }
                        }
                        if (pday.available) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                MetricBadge("بدنه/رنج", "${(pday.bodyToRangeRatio * 100).toInt()}%", AccentCyan, Modifier.weight(1f))
                                MetricBadge("مکان بسته", "${(pday.closeLocation0To1 * 100).toInt()}%", pCol, Modifier.weight(1f))
                                MetricBadge("حجم نسبی", "${"%.2f".format(pday.volumeExpansionRatio)}x", NeonCyan, Modifier.weight(1f))
                                MetricBadge("نوسان روز", "${"%.1f".format(pday.dailyVolatilityPct)}%", NeonGold, Modifier.weight(1f))
                            }
                            Text(
                                text = "توالی چندروزه: ${pday.multiDaySequenceFa} · شباهت تاریخی: ${pday.historicalSimilarityFa}",
                                style = MaterialTheme.typography.labelSmall,
                                color = StormTextSecondary
                            )
                            if (pday.intradayConflict && pday.conflictNoteFa.isNotBlank()) {
                                Text(
                                    text = "تضاد روزانه/میان‌روزی: ${pday.conflictNoteFa}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = WarnAmberGlow
                                )
                            }
                        }
                    }
                }
            }
        }

        // 8 Domains Summary
        item {
            SectionHeader(title = "۸ دامنه تخصصی جنسیس", subtitle = "برای فیلتر کردن روی هر دامنه لمس کنید")
            Spacer(Modifier.height(4.dp))
            StormCard {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    g.domains.forEach { d ->
                        val isSel = selectedDomain == d.id
                        val scoreShow = if (d.isQualityDomain) d.qualityAvg else d.directionalAvg
                        val scoreValid = scoreShow.isFinite()
                        val col = when {
                            !scoreValid -> WarnAmber
                            d.isQualityDomain -> AccentIndigo
                            else -> directionColor(d.stance)
                        }
                        val tag = when {
                            !scoreValid -> "ناموجود"
                            d.isQualityDomain -> "گیت کیفیت"
                            else -> d.stance.name
                        }
                        Surface(
                            onClick = { selectedDomain = if (isSel) null else d.id },
                            shape = RoundedCornerShape(10.dp),
                            color = if (isSel) AccentCyanSoft.copy(alpha = 0.5f) else StormSurfaceElevated,
                            border = BorderStroke(1.dp, if (isSel) AccentCyan else StormBorder.copy(alpha = 0.4f)),
                            modifier = Modifier.testTag("genesis_domain_${d.id}")
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                ScoreProgressBar(
                                    label = "${d.nameFa} ($tag · ${d.availableLessonCount}/${d.lessonCount} فعال)",
                                    score0To100 = if (scoreValid) scoreShow * 10.0 else 0.0,
                                    color = col,
                                    trailingText = if (scoreValid) "${"%.1f".format(scoreShow)}/10" else "—"
                                )
                            }
                        }
                    }
                }
            }
        }

        // Lesson Type Filter Chips
        item {
            LazyRow(
                modifier = Modifier.testTag("genesis_filter_row"),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val modes = listOf(
                    "ALL" to "همه (${g.lessons.size})",
                    "DIR" to "جهت‌دار (${g.lessons.count { it.isDirectional && it.available }})",
                    "GATE" to "گیت کیفیت/ریسک (${g.lessons.count { !it.isDirectional && it.available }})",
                    "BULL" to "صعودی",
                    "BEAR" to "نزولی",
                    "UNAVAIL" to "ناموجود (${g.unavailableLessonCount})"
                )
                items(modes) { (k, lbl) ->
                    FilterChip(
                        selected = filterMode == k,
                        onClick = { filterMode = k },
                        label = { Text(lbl, style = MaterialTheme.typography.labelMedium) },
                        modifier = Modifier.heightIn(min = 48.dp).testTag("genesis_filter_$k"),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = AccentCyanSoft,
                            selectedLabelColor = AccentCyan
                        )
                    )
                }
            }
        }

        items(filteredLessons, key = { it.id }) { lesson ->
            GenesisLessonCard(lesson)
        }

        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun GenesisLessonCard(lesson: GenesisLesson) {
    val isAvailable = lesson.available && lesson.score0To10.isFinite()
    val col = when {
        !isAvailable -> WarnAmber
        !lesson.isDirectional -> if (lesson.score0To10 >= 6.5) NeonCyan else NeonGold
        else -> when (lesson.stance) {
            SignalDirection.LONG -> NeonEmerald
            SignalDirection.SHORT -> NeonMagenta
            SignalDirection.NEUTRAL -> NeonGold
        }
    }

    StormCard(
        borderColor = col.copy(alpha = if (isAvailable) 0.35f else 0.45f),
        modifier = Modifier.testTag("genesis_lesson_${lesson.id}")
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    NeonColorPill(text = "#${lesson.id}", color = if (isAvailable) NeonCyan else WarnAmber)
                    Text(lesson.titleFa, style = MaterialTheme.typography.titleSmall, color = StormTextPrimary)
                }
                NeonColorPill(
                    text = if (isAvailable) "${"%.1f".format(lesson.score0To10)}/10" else "ناموجود",
                    color = col
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "${lesson.role.labelFa} · ${lesson.domainNameFa}",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (!isAvailable) WarnAmberGlow else if (lesson.isDirectional) StormTextSecondary else NeonPurple
                )
                Text(lesson.metricText, style = MonoNumberStyle.copy(fontSize = 11.sp), color = StormTextPrimary)
            }
            Text(
                text = if (isAvailable) lesson.explanationFa else lesson.unavailableReasonFa.ifBlank { lesson.explanationFa },
                style = MaterialTheme.typography.bodySmall,
                color = StormTextSecondary
            )
            if (isAvailable && lesson.conflictsWithFa.isNotBlank()) {
                Text(
                    text = "تعارض: ${lesson.conflictsWithFa}",
                    style = MaterialTheme.typography.labelSmall,
                    color = WarnAmberGlow
                )
            }
        }
    }
}

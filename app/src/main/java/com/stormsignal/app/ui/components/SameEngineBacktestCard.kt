package com.stormsignal.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.stormsignal.app.domain.model.FullBacktestReport
import java.util.Locale

@Composable
fun SameEngineBacktestCard(
    report: FullBacktestReport,
    symbol: String = "",
    modifier: Modifier = Modifier
) {
    val headerLabel = if (symbol.isNotBlank()) {
        "بک‌تست هم‌موتور $symbol (${report.timeframe})"
    } else {
        "بک‌تست هم‌موتور (${report.timeframe})"
    }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("same_engine_backtest_card"),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = headerLabel,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("معاملات: ${report.totalTrades}", style = MaterialTheme.typography.bodySmall)
                Text("برد: ${"%.1f".format(Locale.US, report.winRatePct)}٪", style = MaterialTheme.typography.bodySmall)
                Text(
                    text = "PF: ${if (report.profitFactor.isFinite()) "%.2f".format(Locale.US, report.profitFactor) else "—"}",
                    style = MaterialTheme.typography.bodySmall
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("بازده خالص: ${"%+.2f".format(Locale.US, report.netReturnPct)}٪", style = MaterialTheme.typography.bodySmall)
                Text("TP1 Hit: ${"%.1f".format(Locale.US, report.tp1HitRatePct)}٪", style = MaterialTheme.typography.bodySmall)
                Text("افت سرمایه: ${"%.1f".format(Locale.US, report.maxDrawdownPct)}٪", style = MaterialTheme.typography.bodySmall)
            }
            if (report.gradeStats.isNotEmpty()) {
                val gradeSummary = report.gradeStats.entries
                    .sortedBy { it.key }
                    .joinToString(" | ") { (g, st) ->
                        "$g: ${st.trades} ترید (${"%.0f".format(Locale.US, st.winRatePct)}٪)"
                    }
                Text(
                    text = "تفکیک گرید: $gradeSummary",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (report.insufficientReasonFa.isNotBlank()) {
                Text(
                    text = report.insufficientReasonFa,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}

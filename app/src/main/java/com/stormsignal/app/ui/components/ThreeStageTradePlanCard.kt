package com.stormsignal.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.stormsignal.app.domain.engine.TechnicalBrainEngine
import com.stormsignal.app.domain.model.SignalDirection
import com.stormsignal.app.domain.model.TradePlan
import java.util.Locale

@Composable
fun ThreeStageTradePlanCard(
    plan: TradePlan,
    modifier: Modifier = Modifier
) {
    val sideText = when (plan.side) {
        SignalDirection.LONG -> "خرید / LONG"
        SignalDirection.SHORT -> "فروش / SHORT"
        SignalDirection.NEUTRAL -> "انتظار / صبر"
    }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("three_stage_trade_plan_card"),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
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
                Text(
                    text = "پلن خروج سه‌مرحله‌ای ($sideText)",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.secondaryContainer
                ) {
                    Text(
                        text = if (plan.isProbabilityCalibrated) "کالیبره‌شده" else "تخمین تحلیلی",
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                MetricCell("ورود", TechnicalBrainEngine.formatSmartPrice(plan.entry))
                MetricCell("حد ضرر (SL)", TechnicalBrainEngine.formatSmartPrice(plan.sl))
                MetricCell("تریگر BE", TechnicalBrainEngine.formatSmartPrice(plan.breakevenTriggerPrice))
            }

            HorizontalDivider()

            StageRow(
                title = "مرحله ۱ (${plan.tp1ScaleOutPct}٪ + انتقال SL به BE)",
                price = TechnicalBrainEngine.formatSmartPrice(plan.tp1),
                rr = "R:R ${"%.2f".format(Locale.US, plan.rr1)}"
            )
            StageRow(
                title = "مرحله ۲ (${plan.tp2ScaleOutPct}٪)",
                price = TechnicalBrainEngine.formatSmartPrice(plan.tp2),
                rr = "R:R ${"%.2f".format(Locale.US, plan.rr2)}"
            )
            StageRow(
                title = "مرحله ۳ (${plan.tp3ScaleOutPct}٪ رانر)",
                price = TechnicalBrainEngine.formatSmartPrice(plan.tp3),
                rr = "R:R ${"%.2f".format(Locale.US, plan.rr3)}"
            )

            Text(
                text = "EV خالص: ${"%+.2f".format(Locale.US, plan.evNetPct)}٪ · هزینه رفت‌وبرگشت: ${"%.2f".format(Locale.US, plan.feeSlippagePct)}٪ · ریسک پیشنهادی: ${"%.2f".format(Locale.US, plan.suggestedRiskPerTradePct)}٪",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = plan.invalidationFa,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error
            )
        }
    }
}

@Composable
private fun MetricCell(label: String, value: String) {
    Column(horizontalAlignment = Alignment.Start) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun StageRow(title: String, price: String, rr: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, style = MaterialTheme.typography.bodyMedium)
        Text(
            text = "$price  ($rr)",
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium
        )
    }
}

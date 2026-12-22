package com.stormsignal.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Gavel
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.stormsignal.app.ui.theme.AccentCyan
import com.stormsignal.app.ui.theme.StormTextPrimary
import com.stormsignal.app.ui.theme.StormTextSecondary
import com.stormsignal.app.ui.theme.WarnAmber
import com.stormsignal.app.ui.theme.WarnAmberGlow
import com.stormsignal.app.ui.theme.WarnAmberSoft

@Composable
fun TermsAcceptanceGateScreen(
    onAccept: () -> Unit,
    modifier: Modifier = Modifier
) {
    var checked by rememberSaveable { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 20.dp, vertical = 16.dp)
            .testTag("terms_gate_screen"),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .widthIn(max = 600.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Spacer(Modifier.height(8.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Gavel,
                    contentDescription = "شرایط و قوانین استفاده",
                    tint = AccentCyan,
                    modifier = Modifier.size(28.dp)
                )
                Column {
                    Text(
                        text = "قوانین و سلب مسئولیت",
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = StormTextPrimary
                    )
                    Text(
                        text = "Storm Signal · فقط در اولین ورود",
                        style = MaterialTheme.typography.labelMedium,
                        color = StormTextSecondary
                    )
                }
            }

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = WarnAmberSoft.copy(alpha = 0.28f),
                border = BorderStroke(1.dp, WarnAmber.copy(alpha = 0.50f))
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.WarningAmber,
                        contentDescription = null,
                        tint = WarnAmberGlow,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "بازارهای مالی هیچ قطعیتی ندارند. این برنامه صرفاً یک ابزار کمکی تحلیلی و کشف فرصت است و به هیچ وجه توصیه مالی، تضمین سود یا سیستم معامله خودکار نیست.",
                        style = MaterialTheme.typography.bodySmall.copy(lineHeight = 20.sp),
                        color = WarnAmberGlow
                    )
                }
            }

            ClauseCard(
                title = "۱. ماهیت تحلیلی ابزار",
                body = "تمام نمودارها، اندیکاتورها، ساختارهای پرایس‌اکشن و هشدارهای نمایش‌داده‌شده فقط برای کمک به بررسی داده‌های بازار ارائه می‌شوند و هیچ سفارش خودکاری روی حساب یا صرافی شما ارسال نمی‌شود."
            )
            ClauseCard(
                title = "۲. مسئولیت کامل کاربر",
                body = "تمامی تحلیل‌ها، تصمیم‌گیری‌ها، ورود و خروج معاملات، انتخاب حجم معامله، سودها و زیان‌های احتمالی تنها و تنها بر عهده شخص کاربر است."
            )
            ClauseCard(
                title = "۳. سلب مسئولیت برنامه و توسعه‌دهنده",
                body = "برنامه و توسعه‌دهنده آن هیچ‌گونه مسئولیت مالی، حقوقی یا قراردادی در قبال ضررهای مستقیم یا غیرمستقیم، خطاهای داده صرافی‌ها، تأخیر شبکه یا تصمیمات معاملاتی کاربر ندارند."
            )
            ClauseCard(
                title = "۴. مدیریت سرمایه و حد ضرر",
                body = "پیش از هر تصمیم معاملاتی، حتماً مدیریت سرمایه، نسبت ریسک به ریوارد و حد ضرر (Stop Loss) شخصی خود را رعایت کنید و هرگز سرمایه‌ای را که توان از دست دادن آن را ندارید وارد بازار نکنید."
            )
            Spacer(Modifier.height(4.dp))
        }

        Column(
            modifier = Modifier
                .widthIn(max = 600.dp)
                .fillMaxWidth()
                .padding(top = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Checkbox(
                    checked = checked,
                    onCheckedChange = { checked = it },
                    modifier = Modifier.testTag("terms_checkbox")
                )
                Text(
                    text = "متن بالا را خوانده‌ام و می‌دانم مسئولیت تمام تصمیمات و معاملات فقط بر عهده من است.",
                    style = MaterialTheme.typography.bodySmall.copy(lineHeight = 19.sp),
                    color = StormTextPrimary
                )
            }
            Button(
                onClick = onAccept,
                enabled = checked,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 50.dp)
                    .testTag("accept_terms_button"),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = AccentCyan
                )
            ) {
                Text(
                    text = "قوانین را می‌پذیرم و وارد برنامه می‌شوم",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                )
            }
        }
    }
}

@Composable
private fun ClauseCard(title: String, body: String) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = StormTextPrimary
            )
            Text(
                text = body,
                style = MaterialTheme.typography.bodySmall.copy(lineHeight = 20.sp),
                color = StormTextSecondary
            )
        }
    }
}

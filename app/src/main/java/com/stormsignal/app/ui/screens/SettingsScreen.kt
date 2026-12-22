package com.stormsignal.app.ui.screens

import android.content.res.Configuration
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.stormsignal.app.R
import com.stormsignal.app.data.prefs.AppPreferences
import com.stormsignal.app.ui.theme.MonoNumberStyle
import com.stormsignal.app.ui.theme.StormSignalTheme
import com.stormsignal.app.ui.theme.StormTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun SettingsScreen(
    prefs: AppPreferences,
    hasNotificationPermission: Boolean,
    onToggleDarkTheme: (Boolean) -> Unit,
    onToggleProMode: (Boolean) -> Unit,
    onToggleAlerts: (Boolean) -> Unit,
    onOpenSystemNotificationSettings: () -> Unit,
    onOpenGenesis: () -> Unit,
    onOpenLab: () -> Unit,
    modifier: Modifier = Modifier
) {
    val c = StormTheme.colors
    val lastCheckText = remember(prefs.lastBackgroundCheckMs) {
        if (prefs.lastBackgroundCheckMs <= 0L) "هنوز بررسی پس‌زمینه اجرا نشده"
        else SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.US).format(Date(prefs.lastBackgroundCheckMs))
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("settings_lazy_column"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Appearance Section
        item {
            SettingsCard(title = "ظاهر و تم", icon = if (prefs.isDarkTheme) Icons.Rounded.DarkMode else Icons.Rounded.LightMode) {
                SettingsSwitchRow(
                    title = "حالت تیره (مات نهادی)",
                    subtitle = if (prefs.isDarkTheme) "تم تیره‌ی آرام با کنتراست بالا فعال است" else "تم روشن فعال است",
                    checked = prefs.isDarkTheme,
                    onCheckedChange = onToggleDarkTheme,
                    testTag = "settings_dark_theme_switch"
                )
            }
        }

        // Progressive Disclosure / Pro Mode
        item {
            SettingsCard(title = "ساده‌سازی رابط کاربری", icon = Icons.Rounded.Tune) {
                SettingsSwitchRow(
                    title = "حالت حرفه‌ای",
                    subtitle = if (prefs.isProMode) {
                        "همه‌ی ابزارها، سهم مغزها، ۶۴ درس Genesis، لاگ‌ها و آزمایشگاه نمایش داده می‌شوند."
                    } else {
                        "پیش‌فرض ساده: فقط جهت سیگنال، امتیاز، مرحله، قیمت و یک خط دلیل نمایش داده می‌شود. هیچ قابلیتی حذف نشده است."
                    },
                    checked = prefs.isProMode,
                    onCheckedChange = onToggleProMode,
                    testTag = "settings_pro_mode_switch"
                )
            }
        }

        // Opportunity Alerts Section
        item {
            SettingsCard(
                title = "هشدار فرصت (بررسی دوره‌ای)",
                icon = if (prefs.alertsEnabled && hasNotificationPermission) Icons.Rounded.NotificationsActive else Icons.Rounded.NotificationsOff
            ) {
                SettingsSwitchRow(
                    title = "هشدار فرصت",
                    subtitle = "بررسی ۱۰ کاندید برتر رادار و لیست پیگیری با WorkManager (حداقل بازه‌ی اندروید ۱۵ دقیقه؛ غیر لحظه‌ای). شرط: EARLY یا CONFIRMED بدون کد رد فعال.",
                    checked = prefs.alertsEnabled && hasNotificationPermission,
                    onCheckedChange = onToggleAlerts,
                    testTag = "settings_alerts_switch"
                )

                if (!hasNotificationPermission) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        color = c.warnSoft,
                        border = BorderStroke(1.dp, c.warn.copy(alpha = 0.45f))
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.WarningAmber,
                                    contentDescription = null,
                                    tint = c.warnOnSoft,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = stringResource(R.string.alert_permission_denied_guide),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = c.warnOnSoft
                                )
                            }
                            OutlinedButton(
                                onClick = onOpenSystemNotificationSettings,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("settings_open_notification_prefs"),
                                border = BorderStroke(1.dp, c.warn.copy(alpha = 0.6f))
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(stringResource(R.string.action_open_settings))
                            }
                        }
                    }
                }

                // Quota & Status Summary
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "ضد تکرار: هر نماد، جهت و مرحله حداکثر هر ۴ ساعت یک‌بار · سقف ۱۰ هشدار در روز",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "آخرین بررسی پس‌زمینه: $lastCheckText",
                            style = MonoNumberStyle.copy(fontSize = MaterialTheme.typography.labelSmall.fontSize),
                            color = c.textMuted
                        )
                        Text(
                            text = "ارسال‌شده امروز: ${prefs.alertHistory.sentTodayCount}/10",
                            style = MonoNumberStyle.copy(fontSize = MaterialTheme.typography.labelSmall.fontSize),
                            color = c.textMuted
                        )
                    }
                }

                Text(
                    text = stringResource(R.string.alert_disclaimer),
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                    color = c.infoOnSoft
                )
            }
        }

        // Advanced Tools (Accessible cleanly; expanded note in Pro Mode)
        item {
            SettingsCard(
                title = if (prefs.isProMode) "ابزارهای حرفه‌ای و ممیزی" else "دسترسی به بخش‌های پیشرفته",
                icon = Icons.Rounded.VerifiedUser
            ) {
                SettingsNavRow(
                    title = stringResource(R.string.nav_genesis),
                    subtitle = "فهرست کامل ۶۴ درس جنسیس و وضعیت تایید هر درس",
                    icon = Icons.Rounded.Hub,
                    onClick = onOpenGenesis,
                    testTag = "settings_open_genesis"
                )
                SettingsNavRow(
                    title = stringResource(R.string.nav_lab),
                    subtitle = "آموزش مدل تاریخی/رادار، ورود CSV/JSON، بنچمارک و خروجی ممیزی",
                    icon = Icons.Rounded.Psychology,
                    onClick = onOpenLab,
                    testTag = "settings_open_lab"
                )
            }
        }
    }
}

@Composable
private fun SettingsCard(
    title: String,
    icon: ImageVector,
    content: @Composable () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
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
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            content()
        }
    }
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable { onCheckedChange(!checked) },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag)
        )
    }
}

@Composable
private fun SettingsNavRow(
    title: String,
    subtitle: String,
    icon: ImageVector,
    onClick: () -> Unit,
    testTag: String
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(onClick = onClick)
            .testTag(testTag),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = StormTheme.colors.info,
                modifier = Modifier.size(22.dp)
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Icon(
                imageVector = Icons.Rounded.ChevronLeft,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Preview(name = "Settings Dark RTL", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES, widthDp = 360)
@Composable
private fun PreviewSettingsDark() {
    StormSignalTheme(darkTheme = true) {
        SettingsScreen(
            prefs = AppPreferences(isDarkTheme = true, isProMode = false, alertsEnabled = true),
            hasNotificationPermission = true,
            onToggleDarkTheme = {},
            onToggleProMode = {},
            onToggleAlerts = {},
            onOpenSystemNotificationSettings = {},
            onOpenGenesis = {},
            onOpenLab = {}
        )
    }
}

@Preview(name = "Settings Light Denied 1.3x", showBackground = true, fontScale = 1.3f, widthDp = 360)
@Composable
private fun PreviewSettingsLightDenied() {
    StormSignalTheme(darkTheme = false) {
        SettingsScreen(
            prefs = AppPreferences(isDarkTheme = false, isProMode = true, alertsEnabled = false),
            hasNotificationPermission = false,
            onToggleDarkTheme = {},
            onToggleProMode = {},
            onToggleAlerts = {},
            onOpenSystemNotificationSettings = {},
            onOpenGenesis = {},
            onOpenLab = {}
        )
    }
}

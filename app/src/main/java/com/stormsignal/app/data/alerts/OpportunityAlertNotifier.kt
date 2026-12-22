package com.stormsignal.app.data.alerts

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.stormsignal.app.MainActivity
import com.stormsignal.app.R
import com.stormsignal.app.domain.alerts.OpportunityAlertPolicy

object OpportunityAlertNotifier {
    const val CHANNEL_ID = "storm_opportunities"
    const val GROUP_KEY = "com.stormsignal.app.OPPORTUNITY_ALERTS"
    const val SUMMARY_NOTIFICATION_ID = 9000
    const val EXTRA_ALERT_SYMBOL = "extra_alert_symbol"
    const val ACTION_DISABLE_ALERTS = "com.stormsignal.app.ACTION_DISABLE_OPPORTUNITY_ALERTS"

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    context.getString(R.string.alert_channel_name),
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description = context.getString(R.string.alert_channel_description)
                    setShowBadge(true)
                }
                nm.createNotificationChannel(channel)
            }
        }
    }

    fun hasNotificationPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            NotificationManagerCompat.from(context).areNotificationsEnabled()
        }
    }

    fun cancelAllAlerts(context: Context) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            nm.activeNotifications
                .filter { it.groupKey?.contains(GROUP_KEY) == true || it.id in 9000..9999 }
                .forEach { nm.cancel(it.id) }
        } else {
            nm.cancelAll()
        }
    }

    fun postAlerts(
        context: Context,
        alerts: List<OpportunityAlertPolicy.OpportunityAlertInput>
    ): Set<String> {
        if (alerts.isEmpty()) return emptySet()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return emptySet()
        }
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return emptySet()
        ensureChannel(context)

        val nm = NotificationManagerCompat.from(context)
        val disableIntent = Intent(context, DisableAlertsReceiver::class.java).apply {
            action = ACTION_DISABLE_ALERTS
        }
        val disablePendingIntent = PendingIntent.getBroadcast(
            context,
            9001,
            disableIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val deliveredKeys = LinkedHashSet<String>()
        alerts.take(5).forEachIndexed { idx, item ->
            val openIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(EXTRA_ALERT_SYMBOL, item.symbol)
            }
            val contentPendingIntent = PendingIntent.getActivity(
                context,
                9100 + idx,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.mipmap.ic_launcher_round)
                .setContentTitle(OpportunityAlertPolicy.formatSingleTitle(item))
                .setContentText(OpportunityAlertPolicy.formatSingleBody(item))
                .setStyle(NotificationCompat.BigTextStyle().bigText(OpportunityAlertPolicy.formatSingleBody(item)))
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setAutoCancel(true)
                .setGroup(GROUP_KEY)
                .setContentIntent(contentPendingIntent)
                .addAction(
                    0,
                    context.getString(R.string.action_disable_alerts),
                    disablePendingIntent
                )
                .build()

            val notifId = 9100 + (item.dedupKey.hashCode() and 0x01FF)
            try {
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                    ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.POST_NOTIFICATIONS
                    ) == PackageManager.PERMISSION_GRANTED
                ) {
                    nm.notify(notifId, notification)
                    deliveredKeys.add(item.dedupKey)
                }
            } catch (_: SecurityException) {
                return deliveredKeys
            } catch (_: RuntimeException) {
                // Do not mark undelivered alert as sent.
            }
        }

        if (deliveredKeys.size > 1) {
            val deliveredAlerts = alerts.filter { it.dedupKey in deliveredKeys }
            val (sumTitle, sumText) = OpportunityAlertPolicy.formatGroupSummary(deliveredAlerts)
            val openRadarIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val summaryPendingIntent = PendingIntent.getActivity(
                context,
                SUMMARY_NOTIFICATION_ID,
                openRadarIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val summary = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.mipmap.ic_launcher_round)
                .setContentTitle(sumTitle)
                .setContentText(sumText)
                .setGroup(GROUP_KEY)
                .setGroupSummary(true)
                .setAutoCancel(true)
                .setContentIntent(summaryPendingIntent)
                .addAction(
                    0,
                    context.getString(R.string.action_disable_alerts),
                    disablePendingIntent
                )
                .build()
            try {
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                    ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.POST_NOTIFICATIONS
                    ) == PackageManager.PERMISSION_GRANTED
                ) {
                    nm.notify(SUMMARY_NOTIFICATION_ID, summary)
                }
            } catch (_: SecurityException) {
                // Individual alerts already posted before permission changed.
            } catch (_: RuntimeException) {
                // Summary notification failure does not revoke delivered individual alerts.
            }
        }
        return deliveredKeys
    }
}
